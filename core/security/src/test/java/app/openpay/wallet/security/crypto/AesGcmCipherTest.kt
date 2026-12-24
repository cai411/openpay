package app.openpay.wallet.security.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

class AesGcmCipherTest {
    private val keys = InMemoryKeyProvider()
    private val cipher = AesGcmCipher(keys)
    private val aad = "card:unit-test:v1".toByteArray()
    private val plaintext = "4242424242424242|12/30|JOHN DOE".toByteArray()

    @Test
    fun sealAndOpenRoundTripWithFreshIvAndEnvelopeHeader() {
        val first = cipher.seal("cards", plaintext, aad)
        val second = cipher.seal("cards", plaintext, aad)

        assertEquals(AesGcmCipher.FORMAT_VERSION, first[0].toInt())
        assertEquals(AesGcmCipher.IV_LENGTH_BYTES, first[1].toInt())
        assertEquals(2 + 12 + plaintext.size + 16, first.size)
        assertFalse("fresh IV must make ciphertexts differ", first.contentEquals(second))
        assertFalse("IV must differ per seal", first.copyOfRange(2, 14).contentEquals(second.copyOfRange(2, 14)))
        assertArrayEquals(plaintext, cipher.open("cards", first, aad))
        assertArrayEquals(plaintext, cipher.open("cards", second, aad))
        assertFalse(String(first, Charsets.ISO_8859_1).contains("4242424242424242"))
    }

    @Test
    fun tamperedCiphertextOrTagIsRejected() {
        val sealed = cipher.seal("cards", plaintext, aad)
        val flippedTag = sealed.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0x01).toByte() }
        val flippedCiphertext = sealed.copyOf().also { it[20] = (it[20].toInt() xor 0x01).toByte() }
        val flippedIv = sealed.copyOf().also { it[2] = (it[2].toInt() xor 0x01).toByte() }
        assertThrows(VaultAccessException::class.java) { cipher.open("cards", flippedTag, aad) }
        assertThrows(VaultAccessException::class.java) { cipher.open("cards", flippedCiphertext, aad) }
        assertThrows(VaultAccessException::class.java) { cipher.open("cards", flippedIv, aad) }
    }

    @Test
    fun wrongAssociatedDataOrKeyCannotDecrypt() {
        val sealed = cipher.seal("cards", plaintext, aad)
        assertThrows(VaultAccessException::class.java) {
            cipher.open("cards", sealed, "card:other-row:v1".toByteArray())
        }
        assertThrows(VaultAccessException::class.java) {
            cipher.open("different-key-alias", sealed, aad)
        }
    }

    @Test
    fun malformedEnvelopeIsRejectedBeforeAnyPlaintextIsReturned() {
        val sealed = cipher.seal("cards", plaintext, aad)
        assertThrows(VaultAccessException::class.java) { cipher.open("cards", ByteArray(10), aad) }
        assertThrows(VaultAccessException::class.java) {
            cipher.open("cards", sealed.copyOf().also { it[0] = 2 }, aad)
        }
        assertThrows(VaultAccessException::class.java) {
            cipher.open("cards", sealed.copyOf().also { it[1] = 11 }, aad)
        }
        assertThrows(VaultAccessException::class.java) {
            cipher.open("cards", sealed.copyOf(sealed.size - 1), aad)
        }
    }

    @Test
    fun deletingTheKeyInvalidatesOldEnvelopes() {
        val sealed = cipher.seal("cards", plaintext, aad)
        val oldKey = keys.getOrCreate("cards")
        cipher.deleteKey("cards")
        assertFalse(keys.has("cards"))

        val newKey = keys.getOrCreate("cards")
        assertFalse("deleted alias must generate a brand-new key", oldKey.encoded.contentEquals(newKey.encoded))
        assertThrows(VaultAccessException::class.java) { cipher.open("cards", sealed, aad) }
    }

    @Test
    fun providerFailureIsWrappedAsVaultAccessException() {
        val failing = object : SecretKeyProvider {
            override fun getOrCreate(alias: String): SecretKey = throw IllegalStateException("keystore unavailable")
            override fun deleteKey(alias: String) = throw IllegalStateException("keystore unavailable")
        }
        val broken = AesGcmCipher(failing)
        assertThrows(VaultAccessException::class.java) { broken.seal("cards", plaintext, aad) }
        assertThrows(VaultAccessException::class.java) { broken.deleteKey("cards") }
    }
}

/** Test-only key provider; production keys live in AndroidKeyStore and are never exportable. */
internal class InMemoryKeyProvider : SecretKeyProvider {
    private val keys = mutableMapOf<String, SecretKey>()
    private var generation = 0

    override fun getOrCreate(alias: String): SecretKey = keys.getOrPut(alias) {
        generation++
        SecretKeySpec(ByteArray(32) { index -> (index * 7 + generation * 13).toByte() }, "AES")
    }

    override fun deleteKey(alias: String) {
        keys.remove(alias)
    }

    fun has(alias: String): Boolean = keys.containsKey(alias)
}
