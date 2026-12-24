package app.openpay.wallet.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import app.openpay.wallet.domain.repositories.SettingsRepository
import app.openpay.wallet.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/** Only non-sensitive boolean preferences live in DataStore. No PAN, TOTP secret or CVV. */
class SettingsRepositoryImpl(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {
    private val updateMutex = Mutex()

    override val settings: Flow<AppSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { it.toSettings() }
        .distinctUntilChanged()

    override suspend fun current(): AppSettings = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .first()
        .toSettings()

    override suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings =
        updateMutex.withLock {
            var updated: AppSettings? = null
            dataStore.edit { preferences ->
                val next = transform(preferences.toSettings())
                preferences[Keys.SECURE_FLAG] = next.secureFlag
                preferences[Keys.OFFLINE_MODE] = next.offlineMode
                preferences[Keys.BIN_LOOKUP] = next.binLookupEnabled
                preferences[Keys.ISSUER_ART] = next.issuerArtEnabled
                preferences[Keys.BIOMETRIC_UNLOCK] = next.biometricUnlockEnabled
                preferences[Keys.PASSKEY_UNLOCK] = next.passkeyUnlockEnabled
                preferences[Keys.TOTP_UNLOCK] = next.totpUnlockEnabled
                updated = next
            }
            checkNotNull(updated)
        }

    private fun Preferences.toSettings(): AppSettings = AppSettings(
        secureFlag = this[Keys.SECURE_FLAG] ?: true,
        offlineMode = this[Keys.OFFLINE_MODE] ?: true,
        binLookupEnabled = this[Keys.BIN_LOOKUP] ?: false,
        issuerArtEnabled = this[Keys.ISSUER_ART] ?: false,
        biometricUnlockEnabled = this[Keys.BIOMETRIC_UNLOCK] ?: false,
        passkeyUnlockEnabled = this[Keys.PASSKEY_UNLOCK] ?: false,
        totpUnlockEnabled = this[Keys.TOTP_UNLOCK] ?: false,
    )

    private object Keys {
        val SECURE_FLAG = booleanPreferencesKey("secure_flag")
        val OFFLINE_MODE = booleanPreferencesKey("offline_mode")
        val BIN_LOOKUP = booleanPreferencesKey("bin_lookup_enabled")
        val ISSUER_ART = booleanPreferencesKey("issuer_art_enabled")
        val BIOMETRIC_UNLOCK = booleanPreferencesKey("biometric_unlock_enabled")
        val PASSKEY_UNLOCK = booleanPreferencesKey("passkey_unlock_enabled")
        val TOTP_UNLOCK = booleanPreferencesKey("totp_unlock_enabled")
    }
}
