package app.openpay.wallet.domain.repositories

import app.openpay.wallet.model.AppSettings
import app.openpay.wallet.model.CardRecord
import app.openpay.wallet.model.TotpBindingInfo
import app.openpay.wallet.domain.TotpConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Card persistence boundary. No method accepts or returns a verification value; the type system
 * plus [CardRecord] keep the red line in place even if a future caller is careless.
 */
interface CardRepository {
    val cards: StateFlow<List<CardRecord>>
    suspend fun refresh()
    suspend fun get(id: String): CardRecord?
    suspend fun save(record: CardRecord): CardRecord
    suspend fun delete(id: String)
    suspend fun saveCustomFace(imageBytes: ByteArray): String
    suspend fun loadCustomFace(faceId: String): ByteArray?
    suspend fun deleteCustomFace(faceId: String)
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun current(): AppSettings
    suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings
}

interface TotpRepository {
    val binding: StateFlow<TotpBindingInfo?>
    suspend fun refresh()
    suspend fun readConfig(): TotpConfig?
    suspend fun save(config: TotpConfig)
    suspend fun unbind()
}

/** Optional online issuer artwork; callers decide whether network access is currently allowed. */
interface IssuerArtRepository {
    suspend fun obtain(issuerId: String, allowNetwork: Boolean): ByteArray?
    suspend fun clearCache()
}
