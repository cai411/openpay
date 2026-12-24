package app.openpay.wallet.domain

import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class TotpAlgorithm(val jcaName: String) {
    SHA1("SHA1"),
    SHA256("SHA256"),
    SHA512("SHA512"),
}

data class TotpConfig(
    val issuer: String,
    val account: String,
    val secret: ByteArray,
    val digits: Int = DEFAULT_DIGITS,
    val periodSeconds: Int = DEFAULT_PERIOD,
    val algorithm: TotpAlgorithm = TotpAlgorithm.SHA1,
) {
    init {
        require(issuer.isNotBlank()) { "签发方名称不能为空" }
        require(account.isNotBlank()) { "账号名称不能为空" }
        require(secret.size in 10..64) { "TOTP 密钥长度必须在 10 到 64 字节之间" }
        require(digits in 6..8) { "TOTP 位数仅支持 6 到 8 位" }
        require(periodSeconds in 15..120) { "TOTP 周期必须在 15 到 120 秒之间" }
    }

    fun base32Secret(): String = Base32.encode(secret)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TotpConfig) return false
        return issuer == other.issuer && account == other.account && secret.contentEquals(other.secret) &&
            digits == other.digits && periodSeconds == other.periodSeconds && algorithm == other.algorithm
    }

    override fun hashCode(): Int {
        var result = issuer.hashCode()
        result = 31 * result + account.hashCode()
        result = 31 * result + secret.contentHashCode()
        result = 31 * result + digits
        result = 31 * result + periodSeconds
        result = 31 * result + algorithm.hashCode()
        return result
    }

    companion object {
        const val DEFAULT_DIGITS = 6
        const val DEFAULT_PERIOD = 30
    }
}

object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun encode(data: ByteArray): String {
        val output = StringBuilder()
        var buffer = 0
        var bits = 0
        for (byte in data) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                output.append(ALPHABET[(buffer shr bits) and 0x1F])
            }
            buffer = if (bits == 0) 0 else buffer and ((1 shl bits) - 1)
        }
        if (bits > 0) output.append(ALPHABET[(buffer shl (5 - bits)) and 0x1F])
        return output.toString()
    }

    /**
     * RFC 4648 Base32 without a case-sensitive alphabet. Spaces, hyphens and '=' padding are
     * accepted for manual entry; all other characters and non-zero trailing bits are rejected.
     */
    fun decode(raw: String): ByteArray {
        val cleaned = raw.uppercase().filterNot { it.isWhitespace() || it == '-' || it == '=' }
        if (cleaned.isEmpty()) throw IllegalArgumentException("Base32 密钥为空")
        val output = ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (symbol in cleaned) {
            val value = ALPHABET.indexOf(symbol)
            if (value < 0) throw IllegalArgumentException("密钥含有非 Base32 字符")
            buffer = (buffer shl 5) or value
            bits += 5
            while (bits >= 8) {
                bits -= 8
                output.write((buffer shr bits) and 0xFF)
            }
            buffer = if (bits == 0) 0 else buffer and ((1 shl bits) - 1)
        }
        if (buffer != 0) throw IllegalArgumentException("Base32 密钥的尾部填充无效")
        val decoded = output.toByteArray()
        if (decoded.isEmpty()) throw IllegalArgumentException("Base32 密钥为空")
        return decoded
    }
}

object Totp {
    fun randomSecret(secureRandom: SecureRandom = SecureRandom()): ByteArray =
        ByteArray(20).also(secureRandom::nextBytes)

    fun counterAt(timeMillis: Long, periodSeconds: Int): Long =
        Math.floorDiv(timeMillis / 1000L, periodSeconds.toLong())

    fun codeAt(config: TotpConfig, timeMillis: Long): String =
        code(config, counterAt(timeMillis, config.periodSeconds))

    /** RFC 4226 HMAC truncation; callers must keep the returned code out of logs and storage. */
    fun code(config: TotpConfig, counter: Long): String {
        require(counter >= 0) { "TOTP counter must not be negative" }
        val mac = Mac.getInstance("Hmac${config.algorithm.jcaName}")
        mac.init(SecretKeySpec(config.secret, mac.algorithm))
        val message = ByteArray(8)
        var value = counter
        for (index in 7 downTo 0) {
            message[index] = (value and 0xFF).toByte()
            value = value ushr 8
        }
        val hash = mac.doFinal(message)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        var modulo = 1L
        repeat(config.digits) { modulo *= 10L }
        return (binary.toLong() % modulo).toString().padStart(config.digits, '0')
    }
}

/**
 * Verifies a six-to-eight digit code against the RFC 6238 time step with an optional window.
 * The same verifier instance remembers the highest accepted counter (monotonic replay guard).
 */
class TotpVerifier(private val window: Int = 1) {
    init {
        require(window in 0..5) { "TOTP 容错窗口必须在 0 到 5 个周期之间" }
    }

    private val replayLock = Any()
    private var lastAcceptedCounter: Long? = null

    fun verify(
        config: TotpConfig,
        code: String,
        timeMillis: Long = System.currentTimeMillis(),
        enforceReplayProtection: Boolean = true,
    ): Boolean {
        val candidate = code.filterNot { it.isWhitespace() }
        if (candidate.length != config.digits || candidate.any { it !in '0'..'9' }) return false
        val candidateBytes = candidate.toByteArray(StandardCharsets.US_ASCII)
        val current = Totp.counterAt(timeMillis, config.periodSeconds)
        val first = (current - window).coerceAtLeast(0L)
        val last = current + window
        val matched = mutableListOf<Long>()
        var counter = first
        while (counter <= last) {
            val expected = Totp.code(config, counter).toByteArray(StandardCharsets.US_ASCII)
            if (MessageDigest.isEqual(expected, candidateBytes)) matched += counter
            counter++
        }
        if (matched.isEmpty()) return false
        if (!enforceReplayProtection) return true
        synchronized(replayLock) {
            val lastUsed = lastAcceptedCounter
            val usable = matched.filter { lastUsed == null || it > lastUsed }
            val accepted = usable.maxOrNull() ?: return false
            lastAcceptedCounter = accepted
            return true
        }
    }

    fun resetReplayProtection() {
        synchronized(replayLock) { lastAcceptedCounter = null }
    }
}

object OtpAuthUri {
    private const val FALLBACK_ISSUER = "默认签发方"

    fun build(config: TotpConfig): String {
        val label = "${percentEncode(config.issuer)}:${percentEncode(config.account)}"
        return buildString {
            append("otpauth://totp/").append(label)
            append("?secret=").append(config.base32Secret())
            append("&issuer=").append(percentEncode(config.issuer))
            append("&algorithm=").append(config.algorithm.name)
            append("&digits=").append(config.digits)
            append("&period=").append(config.periodSeconds)
        }
    }

    /**
     * Parses an imported otpauth TOTP URI. HOTP is rejected, as are malformed Base32 secrets,
     * unknown algorithms and parameters outside the supported ranges.
     */
    fun parse(raw: String): TotpConfig {
        try {
            val uri = URI(raw.trim())
            if (!uri.scheme.equals("otpauth", ignoreCase = true) || !uri.host.equals("totp", ignoreCase = true)) {
                throw IllegalArgumentException("仅支持 otpauth://totp/ 链接")
            }
            val rawLabel = uri.rawPath?.trimStart('/')?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("otpauth 链接缺少标签")
            val label = percentDecode(rawLabel)
            val parameters = parseQuery(uri.rawQuery)
            val rawSecret = parameters["secret"]?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("otpauth 链接缺少 secret")
            val secret = Base32.decode(rawSecret)
            if (secret.size !in 10..64) throw IllegalArgumentException("TOTP 密钥长度必须在 10 到 64 字节之间")

            val labelParts = label.split(':', limit = 2)
            val labelIssuer = if (labelParts.size == 2) labelParts[0].trim().takeIf { it.isNotEmpty() } else null
            val account = (if (labelParts.size == 2) labelParts[1] else labelParts[0]).trim()
                .takeIf { it.isNotEmpty() } ?: throw IllegalArgumentException("otpauth 链接缺少账号名称")
            val issuer = parameters["issuer"]?.trim()?.takeIf { it.isNotEmpty() } ?: labelIssuer ?: FALLBACK_ISSUER

            val digits = parseBoundedInt(parameters["digits"], TotpConfig.DEFAULT_DIGITS, 6, 8, "digits")
            val period = parseBoundedInt(parameters["period"], TotpConfig.DEFAULT_PERIOD, 15, 120, "period")
            val algorithm = parameters["algorithm"]?.uppercase()?.let { name ->
                TotpAlgorithm.entries.firstOrNull { it.name == name }
                    ?: throw IllegalArgumentException("不支持的 TOTP 算法: $name")
            } ?: TotpAlgorithm.SHA1

            return TotpConfig(
                issuer = issuer,
                account = account,
                secret = secret,
                digits = digits,
                periodSeconds = period,
                algorithm = algorithm,
            )
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (error: Exception) {
            throw IllegalArgumentException("otpauth 链接格式无效", error)
        }
    }

    private fun parseBoundedInt(raw: String?, default: Int, min: Int, max: Int, field: String): Int {
        val value = if (raw.isNullOrBlank()) default else raw.trim().toIntOrNull()
            ?: throw IllegalArgumentException("$field 必须是整数")
        if (value !in min..max) throw IllegalArgumentException("$field 超出支持范围 $min..$max")
        return value
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (part in rawQuery.split('&')) {
            if (part.isBlank()) continue
            val separator = part.indexOf('=')
            val key = percentDecode(if (separator >= 0) part.substring(0, separator) else part).lowercase()
            val value = if (separator >= 0) percentDecode(part.substring(separator + 1)) else ""
            result[key] = value
        }
        return result
    }

    private fun percentDecode(value: String): String =
        URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8)

    private fun percentEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")
}
