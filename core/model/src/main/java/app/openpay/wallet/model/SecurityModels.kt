package app.openpay.wallet.model

enum class AuthMethod { PASSKEY, BIOMETRIC, TOTP }

sealed interface AuthResult {
    data class Success(val method: AuthMethod) : AuthResult
    data object Cancelled : AuthResult
    data object NotAvailable : AuthResult
    data object NotConfigured : AuthResult
    data class Failed(val userMessage: String) : AuthResult
}

data class AppSettings(
    val secureFlag: Boolean = true,
    val offlineMode: Boolean = true,
    val binLookupEnabled: Boolean = false,
    val issuerArtEnabled: Boolean = false,
    val biometricUnlockEnabled: Boolean = false,
    val passkeyUnlockEnabled: Boolean = false,
    val totpUnlockEnabled: Boolean = false,
) {
    val requiresUnlock: Boolean
        get() = biometricUnlockEnabled || passkeyUnlockEnabled || totpUnlockEnabled

    val binNetworkAllowed: Boolean
        get() = !offlineMode && binLookupEnabled

    val artNetworkAllowed: Boolean
        get() = !offlineMode && issuerArtEnabled
}

data class TotpBindingInfo(
    val issuer: String,
    val account: String,
)

/** Transient material shown only during a bind/rotate or after an explicit sensitive reveal. */
data class TotpSetup(
    val issuer: String,
    val account: String,
    val uri: String,
    val manualKey: String,
)

enum class PasskeyOutcome {
    VERIFIED,
    REJECTED,
    CANCELLED,
    NOT_CONFIGURED,
    UNAVAILABLE,
    FAILED,
}

data class PasskeyCredentialSummary(
    val userName: String,
    val configured: Boolean,
    val registered: Boolean,
)
