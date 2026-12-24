package app.openpay.wallet.data.repository

import app.openpay.wallet.data.DataTestKeyProvider
import app.openpay.wallet.domain.Base32
import app.openpay.wallet.domain.TotpAlgorithm
import app.openpay.wallet.domain.TotpConfig
import app.openpay.wallet.model.TotpBindingInfo
import app.openpay.wallet.security.crypto.AesGcmCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EncryptedTotpRepositoryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val keys = DataTestKeyProvider()
    private val file: File get() = File(temp.root, "totp/totp.v1.enc")

    private fun repository() = EncryptedTotpRepository(
        cipher = AesGcmCipher(keys),
        file = file,
        ioDispatcher = Dispatchers.Unconfined,
    )

    private fun config(seed: Int = 1) = TotpConfig(
        issuer = "OpenPay 钱包",
        account = "local",
        secret = ByteArray(20) { index -> (index * 3 + seed).toByte() },
        digits = 6,
        periodSeconds = 30,
        algorithm = TotpAlgorithm.SHA1,
    )

    @Test
    fun saveEncryptsSeedAndRoundTripsThroughANewRepositoryInstance() = runBlocking {
        val seed = config(seed = 5)
        val repository = repository()
        repository.save(seed)

        assertEquals(TotpBindingInfo(seed.issuer, seed.account), repository.binding.value)
        assertTrue(file.isFile)
        val stored = file.readBytes()
        assertFalse("Base32 seed must never be stored in plaintext", String(stored, Charsets.ISO_8859_1).contains(seed.base32Secret()))
        assertFalse(String(stored, Charsets.ISO_8859_1).contains("OpenPay"))

        val reopened = repository()
        reopened.refresh()
        assertEquals(TotpBindingInfo(seed.issuer, seed.account), reopened.binding.value)
        val loaded = reopened.readConfig()
        assertEquals(seed, loaded)
        assertTrue(seed.secret.contentEquals(loaded!!.secret))
    }

    @Test
    fun corruptedCiphertextReturnsNullAndClearsRefreshedBinding() = runBlocking {
        val repository = repository()
        repository.save(config())
        file.writeBytes(byteArrayOf(1, 2, 3, 4))

        repository.refresh()
        assertNull(repository.binding.value)
        assertNull(repository.readConfig())
    }

    @Test
    fun unbindDeletesFileAndKeyAndAllowsFreshBinding() = runBlocking {
        val repository = repository()
        repository.save(config(seed = 2))
        assertTrue(keys.has(AesGcmCipher.ALIAS_TOTP))

        repository.unbind()
        assertNull(repository.binding.value)
        assertNull(repository.readConfig())
        assertFalse(file.exists())
        assertFalse(keys.has(AesGcmCipher.ALIAS_TOTP))

        val next = config(seed = 9)
        repository.save(next)
        assertTrue(keys.has(AesGcmCipher.ALIAS_TOTP))
        assertEquals(next, repository.readConfig())
    }

    @Test
    fun readConfigReturnsNullWhenFileDoesNotExist() = runBlocking {
        val repository = repository()
        repository.refresh()
        assertNull(repository.binding.value)
        assertNull(repository.readConfig())
    }
}
