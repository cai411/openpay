package app.openpay.wallet.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import app.openpay.wallet.data.db.WalletDatabase
import app.openpay.wallet.data.repository.SettingsRepositoryImpl
import app.openpay.wallet.domain.repositories.SettingsRepository

fun createWalletDatabase(context: Context): WalletDatabase =
    Room.databaseBuilder(context.applicationContext, WalletDatabase::class.java, "openpay-wallet.db").build()

fun createSettingsRepository(context: Context): SettingsRepository {
    val appContext = context.applicationContext
    return SettingsRepositoryImpl(
        PreferenceDataStoreFactory.create(
            produceFile = { appContext.preferencesDataStoreFile("openpay_settings") },
        ),
    )
}
