package app.openpay.wallet

import android.app.Application
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import app.openpay.wallet.data.DataJson
import app.openpay.wallet.data.assets.ConfigAssetSource
import app.openpay.wallet.data.createSettingsRepository
import app.openpay.wallet.data.createWalletDatabase
import app.openpay.wallet.data.face.DefaultIssuerArtRepository
import app.openpay.wallet.data.network.HttpBinLookupSource
import app.openpay.wallet.data.network.HttpIssuerArtSource
import app.openpay.wallet.data.network.WalletHttp
import app.openpay.wallet.data.repository.EncryptedCardRepository
import app.openpay.wallet.data.repository.EncryptedTotpRepository
import app.openpay.wallet.domain.CardIdentifier
import app.openpay.wallet.domain.CardThemeResolver
import app.openpay.wallet.domain.auth.PasskeyBackend
import app.openpay.wallet.domain.auth.PasskeyGateway
import app.openpay.wallet.domain.auth.PasskeyManager
import app.openpay.wallet.domain.repositories.CardRepository
import app.openpay.wallet.domain.repositories.IssuerArtRepository
import app.openpay.wallet.domain.repositories.SettingsRepository
import app.openpay.wallet.domain.usecase.CardRecognitionUseCase
import app.openpay.wallet.domain.usecase.IssuerArtSource
import app.openpay.wallet.security.SensitiveClipboard
import app.openpay.wallet.security.auth.CredentialManagerPasskeyGateway
import app.openpay.wallet.security.auth.PasskeyAuthProvider
import app.openpay.wallet.security.auth.UnconfiguredPasskeyBackend
import app.openpay.wallet.security.crypto.AesGcmCipher
import app.openpay.wallet.security.crypto.KeystoreKeyProvider
import java.io.File

/**
 * Single composition root (manual DI). Replace [passkeyBackend] or the optional network URLs
 * here/through Gradle properties to integrate a backend without touching any screen.
 */
class AppContainer(private val application: Application) {
    @Volatile
    private var currentActivity: FragmentActivity? = null

    fun attachActivity(activity: FragmentActivity?) {
        currentActivity = activity
    }

    private val activityContextProvider: () -> Context = { currentActivity ?: application }

    private val json = DataJson.default
    private val configSource = ConfigAssetSource(application.assets, json)
    val catalog = configSource.loadCatalog()
    private val themeRegistry = configSource.loadThemes(catalog)
    val themeResolver = CardThemeResolver(themeRegistry.themes)

    private val database = createWalletDatabase(application)
    private val cipher = AesGcmCipher(KeystoreKeyProvider())

    val settingsRepository: SettingsRepository = createSettingsRepository(application)
    val cardRepository: CardRepository = EncryptedCardRepository(
        dao = database.cardDao(),
        cipher = cipher,
        facesDir = File(application.filesDir, "faces"),
        json = json,
    )
    val totpRepository = EncryptedTotpRepository(
        cipher = cipher,
        file = File(application.filesDir, "totp/totp.v1.enc"),
        json = json,
    )

    val passkeyGateway: PasskeyGateway = CredentialManagerPasskeyGateway(
        credentialManager = CredentialManager.create(application),
        activityContextProvider = activityContextProvider,
    )
    val passkeyBackend: PasskeyBackend = UnconfiguredPasskeyBackend()
    val passkeyManager: PasskeyManager = PasskeyAuthProvider(passkeyBackend, passkeyGateway)

    private val httpClient = WalletHttp.createClient()
    private val binLookupSource = HttpBinLookupSource(BuildConfig.BIN_LOOKUP_URL, httpClient, json)
    private val issuerArtSource: IssuerArtSource? = BuildConfig.ISSUER_ART_BASE_URL
        .takeIf { it.isNotBlank() }
        ?.let { HttpIssuerArtSource(it, httpClient) }

    val recognitionUseCase = CardRecognitionUseCase(
        identifier = CardIdentifier(catalog),
        catalog = catalog,
        binLookup = binLookupSource,
        settingsRepository = settingsRepository,
    )
    val issuerArtRepository: IssuerArtRepository = DefaultIssuerArtRepository(
        source = issuerArtSource,
        cacheDir = File(application.cacheDir, "issuer-art"),
    )
    val sensitiveClipboard = SensitiveClipboard(application)
}
