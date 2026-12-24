package app.openpay.wallet.data.repository

import app.openpay.wallet.data.DataJson
import app.openpay.wallet.domain.Base32
import app.openpay.wallet.domain.TotpAlgorithm
import app.openpay.wallet.domain.TotpConfig
import app.openpay.wallet.domain.repositories.TotpRepository
import app.openpay.wallet.model.TotpBindingInfo
import app.openpay.wallet.security.crypto.AesGcmCipher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Stores the TOTP seed in a single Keystore-encrypted file. The seed is only persisted after
 * a valid code from the new binding was confirmed by the caller; otherwise it stays in memory.
 */
class EncryptedTotpRepository(
    private val cipher: AesGcmCipher,
    private val file: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val json: Json = DataJson.default,
) : TotpRepository {
    private val mutableBinding = MutableStateFlow<TotpBindingInfo?>(null)
    override val binding: StateFlow<TotpBindingInfo?> = mutableBinding.asStateFlow()
    private val mutex = Mutex()

    override suspend fun refresh() {
        withContext(ioDispatcher) {
            mutex.withLock {
                val config = readLocked()
                mutableBinding.value = config?.let { TotpBindingInfo(it.issuer, it.account) }
            }
        }
    }

    override suspend fun readConfig(): TotpConfig? = withContext(ioDispatcher) {
        mutex.withLock { readLocked() }
    }

    override suspend fun save(config: TotpConfig) {
        withContext(ioDispatcher) {
            mutex.withLock {
                val payload = StoredTotp(
                    issuer = config.issuer,
                    account = config.account,
                    secretBase32 = config.base32Secret(),
                    digits = config.digits,
                    periodSeconds = config.periodSeconds,
                    algorithm = config.algorithm.name,
                )
                val plain = json.encodeToString(payload).toByteArray(StandardCharsets.UTF_8)
                try {
                    val sealed = try {
                        cipher.seal(AesGcmCipher.ALIAS_TOTP, plain, AAD)
                    } finally {
                        plain.fill(0)
                    }
                    file.parentFile?.mkdirs()
                    val temp = File(file.parentFile, "${file.name}.tmp")
                    try {
                        temp.writeBytes(sealed)
                        try {
                            Files.move(
                                temp.toPath(),
                                file.toPath(),
                                StandardCopyOption.ATOMIC_MOVE,
                                StandardCopyOption.REPLACE_EXISTING,
                            )
                        } catch (error: Exception) {
                            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        }
                    } finally {
                        sealed.fill(0)
                        if (temp.exists()) temp.delete()
                    }
                } finally {
                    plain.fill(0)
                }
                mutableBinding.value = TotpBindingInfo(config.issuer, config.account)
            }
        }
    }

    override suspend fun unbind() {
        withContext(ioDispatcher) {
            mutex.withLock {
                if (file.exists() && !file.delete()) throw IllegalStateException("无法删除 TOTP 密文")
                runCatching { cipher.deleteKey(AesGcmCipher.ALIAS_TOTP) }
                mutableBinding.value = null
            }
        }
    }

    private fun readLocked(): TotpConfig? {
        if (!file.exists()) return null
        return try {
            val plain = cipher.open(AesGcmCipher.ALIAS_TOTP, file.readBytes(), AAD)
            try {
                val stored = json.decodeFromString<StoredTotp>(plain.toString(StandardCharsets.UTF_8))
                val algorithm = TotpAlgorithm.entries.firstOrNull { it.name == stored.algorithm } ?: return null
                TotpConfig(
                    issuer = stored.issuer,
                    account = stored.account,
                    secret = Base32.decode(stored.secretBase32),
                    digits = stored.digits,
                    periodSeconds = stored.periodSeconds,
                    algorithm = algorithm,
                )
            } finally {
                plain.fill(0)
            }
        } catch (error: Exception) {
            null
        }
    }

    @Serializable
    private data class StoredTotp(
        val issuer: String,
        val account: String,
        val secretBase32: String,
        val digits: Int,
        val periodSeconds: Int,
        val algorithm: String,
    )

    private companion object {
        val AAD = "totp:v1".toByteArray(StandardCharsets.UTF_8)
    }
}
