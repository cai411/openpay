package app.openpay.wallet.data.repository

import app.openpay.wallet.data.DataTestKeyProvider
import app.openpay.wallet.data.FakeCardDao
import app.openpay.wallet.model.CardRecord
import app.openpay.wallet.security.crypto.AesGcmCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

class EncryptedCardRepositoryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val dao = FakeCardDao()
    private val keys = DataTestKeyProvider()
    private val facesDir: File get() = File(temp.root, "faces")

    private fun newRepository(
        clock: () -> Long = { 5_000L },
        idGenerator: () -> String = { UUID.randomUUID().toString() },
    ) = EncryptedCardRepository(
        dao = dao,
        cipher = AesGcmCipher(keys),
        facesDir = facesDir,
        ioDispatcher = Dispatchers.Unconfined,
        clock = clock,
        idGenerator = idGenerator,
    )

    private fun record(
        id: String,
        pan: String = "4242424242424242",
        customFaceId: String? = null,
    ) = CardRecord(
        id = id,
        pan = pan,
        expiryMonth = 12,
        expiryYear = 2030,
        holderName = "JOHN DOE",
        label = "日常",
        notes = "测试备注",
        kindId = "credit",
        schemeId = "visa",
        customFaceId = customFaceId,
        createdAt = 100L,
    )

    @Test
    fun savedRowContainsOnlyCiphertextAndReloadReturnsPlaintext() = runBlocking {
        val repository = newRepository()
        val saved = repository.save(record("card-1", pan = "4242 4242 4242 4242"))

        assertEquals("4242424242424242", saved.pan)
        assertEquals(100L, saved.createdAt)
        assertEquals(5_000L, saved.updatedAt)
        val row = dao.rows.getValue("card-1")
        assertEquals(5_000L, row.updatedAt)
        val storedAsLatin1 = String(row.sealedBlob, Charsets.ISO_8859_1)
        assertFalse(storedAsLatin1.contains("4242424242424242"))
        assertFalse(storedAsLatin1.contains("JOHN DOE"))
        assertFalse("face id column must not be stored", storedAsLatin1.contains("face"))

        repository.refresh()
        assertEquals(listOf(saved), repository.cards.value)
        assertEquals(saved, repository.get("card-1"))
    }

    @Test
    fun ciphertextSwappedBetweenRowsIsRejectedByAad() = runBlocking {
        var now = 1_000L
        val repository = newRepository(clock = { now })
        repository.save(record("card-1"))
        now = 2_000L
        repository.save(record("card-2", pan = "5555555555554444"))

        val originalFirst = dao.rows.getValue("card-1").sealedBlob.copyOf()
        dao.rows["card-2"] = dao.rows.getValue("card-2").copy(sealedBlob = originalFirst)
        repository.refresh()

        assertEquals(listOf("card-1"), repository.cards.value.map { it.id })
        assertNull(repository.get("card-2"))
    }

    @Test
    fun tamperedBlobIsDroppedInsteadOfCrashingRefresh() = runBlocking {
        val repository = newRepository()
        repository.save(record("card-1"))
        val tampered = dao.rows.getValue("card-1").sealedBlob.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0x01).toByte()
        dao.upsert(dao.rows.getValue("card-1").copy(sealedBlob = tampered))

        repository.refresh()
        assertTrue(repository.cards.value.isEmpty())
        assertNull(repository.get("card-1"))
    }

    @Test
    fun customFaceIsSealedOnDiskAndDeletedTogetherWithTheCard() = runBlocking {
        val repository = newRepository()
        val image = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 13, 10, 26, 10, 1, 2, 3, 4, 5, 6)
        val faceId = repository.saveCustomFace(image)
        val faceFile = File(facesDir, "$faceId.face")
        assertTrue(faceFile.isFile)
        assertFalse("face bytes must be encrypted at rest", faceFile.readBytes().contentEquals(image))
        assertArrayEquals(image, repository.loadCustomFace(faceId))

        repository.save(record("card-1", customFaceId = faceId))
        repository.delete("card-1")
        assertNull(repository.get("card-1"))
        assertNull(repository.loadCustomFace(faceId))
        assertFalse(faceFile.exists())
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun invalidFaceIdsCannotEscapeTheFacesDirectory() = runBlocking {
        val repository = newRepository()
        assertNull(repository.loadCustomFace("../outside"))
        assertNull(repository.loadCustomFace("a/b"))
        assertNull(repository.loadCustomFace(""))
        repository.deleteCustomFace("../../outside")
        assertNotNull(repository)

        val badIdRepository = newRepository(idGenerator = { "../escape" })
        val image = byteArrayOf(1, 2, 3)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { badIdRepository.saveCustomFace(image) }
        }
        assertFalse(File(temp.root, "escape.face").exists())
    }

    @Test
    fun oversizedCustomFaceIsRejected() {
        val repository = newRepository()
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.saveCustomFace(ByteArray(EncryptedCardRepository.MAX_FACE_BYTES + 1)) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.saveCustomFace(ByteArray(0)) }
        }
    }
}
