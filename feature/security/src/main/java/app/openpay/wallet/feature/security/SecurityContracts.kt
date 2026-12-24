package app.openpay.wallet.feature.security

import app.openpay.wallet.model.AppSettings
import app.openpay.wallet.model.AuthResult
import app.openpay.wallet.model.PasskeyCredentialSummary
import app.openpay.wallet.model.PasskeyOutcome
import app.openpay.wallet.model.TotpBindingInfo
import app.openpay.wallet.model.TotpSetup

data class SecurityScreenState(
    val settings: AppSettings = AppSettings(),
    val passkey: PasskeyCredentialSummary = PasskeyCredentialSummary("local-user", false, false),
    val totpBinding: TotpBindingInfo? = null,
    val totpSetup: TotpSetup? = null,
    val totpNotice: String? = null,
    val passkeyNotice: String? = null,
    val biometricNotice: String? = null,
    val privacyNotice: String? = null,
    val totpClipboardRemainingSeconds: Int? = null,
)

/** Outcome of confirming a pending TOTP binding without conflating bad codes with storage errors. */
sealed interface TotpConfirmResult {
    data object Confirmed : TotpConfirmResult
    data object InvalidCode : TotpConfirmResult
    data object NoPending : TotpConfirmResult
    data class Failed(val diagnostic: String) : TotpConfirmResult
}

/**
 * Security screen talks to this boundary only. Authentication prompts and persistence are
 * implemented by the app container; the screen never touches Credential Manager, Keystore or
 * DataStore directly.
 */
interface SecurityActions {
    fun generateTotpSetup(issuer: String, account: String)
    suspend fun importTotpUri(uri: String): Boolean
    suspend fun confirmTotpSetup(code: String): TotpConfirmResult
    suspend fun rotateTotpWithCurrentCode(code: String): Boolean
    suspend fun unbindTotpWithCurrentCode(code: String): Boolean
    fun cancelTotpSetup()
    /** Copies the pending TOTP manual key for explicit paste into an authenticator app. */
    fun copyTotpSetupKey(): Boolean

    suspend fun registerPasskey(): PasskeyOutcome
    fun disablePasskey()
    suspend fun enableBiometric(): AuthResult
    fun disableBiometric()

    fun setSecureFlag(enabled: Boolean)
    fun setOfflineMode(enabled: Boolean)
    fun setBinLookupEnabled(enabled: Boolean)
    fun setIssuerArtEnabled(enabled: Boolean)
    fun clearArtCache()
}
