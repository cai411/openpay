package app.openpay.wallet.security.crypto

import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

class VaultAccessException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Envelope format: version(1) | ivLength(1) | iv(12) | ciphertext + 16-byte GCM tag.
 * The Cipher provider generates a fresh IV for every seal call. AndroidKeyStore keys are
 * created with randomized encryption required, which forbids a caller-supplied encryption IV.
 */
class AesGcmCipher(
    private val keyProvider: SecretKeyProvider,
) {
    fun seal(alias: String, plaintext: ByteArray, associatedData: ByteArray): ByteArray {
        try {
            val key = keyProvider.getOrCreate(alias)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            // Do not pass GCMParameterSpec(s) here: AndroidKeyStore rejects a caller-provided
            // IV in ENCRYPT_MODE with InvalidAlgorithmParameterException. The provider generates
            // the IV; it is retrieved below and stored in our envelope for decryption.
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(associatedData)
            val ciphertext = cipher.doFinal(plaintext)
            val iv = cipher.iv ?: throw GeneralSecurityException("Cipher provider did not generate an IV")
            if (iv.size != IV_LENGTH_BYTES) throw GeneralSecurityException("Unexpected GCM IV length")
            return ByteArray(2 + iv.size + ciphertext.size).also { output ->
                output[0] = FORMAT_VERSION.toByte()
                output[1] = iv.size.toByte()
                iv.copyInto(output, destinationOffset = 2)
                ciphertext.copyInto(output, destinationOffset = 2 + iv.size)
            }
        } catch (error: Exception) {
            throw VaultAccessException("无法加密本地数据", error)
        }
    }

    fun open(alias: String, envelope: ByteArray, associatedData: ByteArray): ByteArray {
        if (envelope.size < HEADER_BYTES + IV_LENGTH_BYTES + TAG_BYTES) {
            throw VaultAccessException("密文信封长度无效")
        }
        if (envelope[0].toInt() != FORMAT_VERSION) throw VaultAccessException("不支持的密文版本")
        val ivLength = envelope[1].toInt() and 0xFF
        if (ivLength != IV_LENGTH_BYTES) throw VaultAccessException("密文 IV 长度无效")
        val iv = envelope.copyOfRange(HEADER_BYTES, HEADER_BYTES + ivLength)
        val ciphertext = envelope.copyOfRange(HEADER_BYTES + ivLength, envelope.size)
        try {
            val key = keyProvider.getOrCreate(alias)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(associatedData)
            return cipher.doFinal(ciphertext)
        } catch (error: GeneralSecurityException) {
            throw VaultAccessException("本地数据校验失败", error)
        } catch (error: Exception) {
            throw VaultAccessException("无法读取本地数据", error)
        }
    }

    /** Removes a Keystore alias, for example after TOTP unbind. */
    fun deleteKey(alias: String) {
        try {
            keyProvider.deleteKey(alias)
        } catch (error: Exception) {
            throw VaultAccessException("无法移除本地密钥", error)
        }
    }

    companion object {
        const val FORMAT_VERSION = 1
        const val IV_LENGTH_BYTES = 12
        const val TAG_BITS = 128
        private const val TAG_BYTES = TAG_BITS / 8
        private const val HEADER_BYTES = 2
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        const val ALIAS_CARDS = "openpay.card.vault.v1"
        const val ALIAS_TOTP = "openpay.totp.v1"
        const val ALIAS_FACE = "openpay.face.v1"
    }
}
