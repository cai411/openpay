package app.openpay.wallet.data

import app.openpay.wallet.data.db.CardDao
import app.openpay.wallet.data.db.CardEntity
import app.openpay.wallet.security.crypto.SecretKeyProvider
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

internal class DataTestKeyProvider : SecretKeyProvider {
    private val keys = mutableMapOf<String, SecretKey>()
    private var generation = 0

    override fun getOrCreate(alias: String): SecretKey = keys.getOrPut(alias) {
        generation++
        SecretKeySpec(ByteArray(32) { index -> (index * 11 + generation * 17).toByte() }, "AES")
    }

    override fun deleteKey(alias: String) {
        keys.remove(alias)
    }

    fun has(alias: String): Boolean = keys.containsKey(alias)
}

internal class FakeCardDao : CardDao {
    val rows = linkedMapOf<String, CardEntity>()

    override suspend fun all(): List<CardEntity> = rows.values.sortedByDescending { it.updatedAt }

    override suspend fun byId(id: String): CardEntity? = rows[id]

    override suspend fun upsert(entity: CardEntity) {
        rows[entity.id] = entity
    }

    override suspend fun deleteById(id: String) {
        rows.remove(id)
    }
}
