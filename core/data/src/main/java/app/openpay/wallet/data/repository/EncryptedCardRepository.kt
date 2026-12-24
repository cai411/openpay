package app.openpay.wallet.data.repository

import app.openpay.wallet.data.DataJson
import app.openpay.wallet.data.db.CardDao
import app.openpay.wallet.data.db.CardEntity
import app.openpay.wallet.domain.CardNumberFormatter
import app.openpay.wallet.domain.repositories.CardRepository
import app.openpay.wallet.model.CardRecord
import app.openpay.wallet.security.crypto.AesGcmCipher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Each card is sealed individually with AES-256-GCM under a non-exportable Android Keystore key.
 * AAD binds the ciphertext to its record ID, so blobs cannot be swapped between rows.
 */
class EncryptedCardRepository(
    private val dao: CardDao,
    private val cipher: AesGcmCipher,
    private val facesDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val json: Json = DataJson.default,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : CardRepository {
    private val mutableCards = MutableStateFlow<List<CardRecord>>(emptyList())
    override val cards: StateFlow<List<CardRecord>> = mutableCards.asStateFlow()
    private val mutex = Mutex()

    override suspend fun refresh() {
        withContext(ioDispatcher) {
            mutex.withLock { reloadLocked() }
        }
    }

    override suspend fun get(id: String): CardRecord? = withContext(ioDispatcher) {
        mutex.withLock {
            dao.byId(id)?.let { entity -> decryptOrNull(entity) }
                ?: mutableCards.value.firstOrNull { it.id == id }
        }
    }

    override suspend fun save(record: CardRecord): CardRecord = withContext(ioDispatcher) {
        mutex.withLock {
            require(record.id.isNotBlank()) { "卡片 ID 不能为空" }
            val normalized = record.copy(pan = CardNumberFormatter.digitsOnly(record.pan))
            val stored = normalized.copy(
                createdAt = if (normalized.createdAt == 0L) clock() else normalized.createdAt,
                updatedAt = clock(),
            )
            val entity = encrypt(stored)
            dao.upsert(entity)
            val updated = (mutableCards.value.filterNot { it.id == stored.id } + stored)
                .sortedByDescending { it.updatedAt }
            mutableCards.value = updated
            stored
        }
    }

    override suspend fun delete(id: String) {
        withContext(ioDispatcher) {
            mutex.withLock {
                val existing = mutableCards.value.firstOrNull { it.id == id }
                    ?: dao.byId(id)?.let { entity -> decryptOrNull(entity) }
                dao.deleteById(id)
                existing?.customFaceId?.let { faceId -> safeFaceFile(faceId)?.delete() }
                mutableCards.value = mutableCards.value.filterNot { it.id == id }
            }
        }
    }

    override suspend fun saveCustomFace(imageBytes: ByteArray): String = withContext(ioDispatcher) {
        require(imageBytes.isNotEmpty()) { "自定义卡面不能为空" }
        require(imageBytes.size <= MAX_FACE_BYTES) { "自定义卡面过大" }
        val faceId = idGenerator()
        require(FACE_ID.matches(faceId)) { "卡面 ID 格式无效" }
        val sealed = cipher.seal(AesGcmCipher.ALIAS_FACE, imageBytes, faceAad(faceId))
        facesDir.mkdirs()
        val destination = File(facesDir, "$faceId.face")
        val temp = File(facesDir, "$faceId.tmp")
        try {
            temp.writeBytes(sealed)
            if (!temp.renameTo(destination)) {
                temp.delete()
                throw IllegalStateException("无法保存自定义卡面")
            }
        } finally {
            sealed.fill(0)
            if (temp.exists()) temp.delete()
        }
        faceId
    }

    override suspend fun loadCustomFace(faceId: String): ByteArray? = withContext(ioDispatcher) {
        val file = safeFaceFile(faceId) ?: return@withContext null
        if (!file.exists()) return@withContext null
        try {
            cipher.open(AesGcmCipher.ALIAS_FACE, file.readBytes(), faceAad(faceId))
        } catch (error: Exception) {
            null
        }
    }

    override suspend fun deleteCustomFace(faceId: String) {
        withContext(ioDispatcher) {
            safeFaceFile(faceId)?.delete()
        }
    }

    private suspend fun reloadLocked() {
        mutableCards.value = dao.all()
            .mapNotNull { decryptOrNull(it) }
            .sortedByDescending { it.updatedAt }
    }

    private fun encrypt(record: CardRecord): CardEntity {
        val plain = json.encodeToString(record).toByteArray(StandardCharsets.UTF_8)
        try {
            val sealed = cipher.seal(AesGcmCipher.ALIAS_CARDS, plain, cardAad(record.id))
            return CardEntity(id = record.id, sealedBlob = sealed, updatedAt = record.updatedAt)
        } finally {
            plain.fill(0)
        }
    }

    private fun decryptOrNull(entity: CardEntity): CardRecord? {
        return try {
            val plain = cipher.open(AesGcmCipher.ALIAS_CARDS, entity.sealedBlob, cardAad(entity.id))
            try {
                val decoded = json.decodeFromString<CardRecord>(plain.toString(StandardCharsets.UTF_8))
                if (decoded.id == entity.id) decoded else null
            } finally {
                plain.fill(0)
            }
        } catch (error: Exception) {
            null
        }
    }

    private fun safeFaceFile(faceId: String): File? {
        if (!FACE_ID.matches(faceId)) return null
        return File(facesDir, "$faceId.face")
    }

    private fun cardAad(id: String): ByteArray = "card:$id:v1".toByteArray(StandardCharsets.UTF_8)

    private fun faceAad(faceId: String): ByteArray = "face:$faceId:v1".toByteArray(StandardCharsets.UTF_8)

    companion object {
        const val MAX_FACE_BYTES = 1_500_000
        private val FACE_ID = Regex("^[A-Za-z0-9_-]{1,64}$")
    }
}
