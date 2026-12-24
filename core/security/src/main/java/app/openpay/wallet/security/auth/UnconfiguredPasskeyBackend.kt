package app.openpay.wallet.security.auth

import app.openpay.wallet.domain.auth.PasskeyAuthenticationResult
import app.openpay.wallet.domain.auth.PasskeyBackend
import app.openpay.wallet.domain.auth.PasskeyCreationOptions
import app.openpay.wallet.domain.auth.PasskeyRegistrationResult
import app.openpay.wallet.domain.auth.PasskeyRequestOptions

/**
 * Safe default until a real relying-party backend is supplied in AppContainer. It deliberately
 * cannot produce a verified result, so Passkey UI stays disabled instead of faking success.
 */
class UnconfiguredPasskeyBackend : PasskeyBackend {
    override suspend fun isConfigured(): Boolean = false
    override suspend fun beginRegistration(userName: String, displayName: String): PasskeyCreationOptions? = null
    override suspend fun finishRegistration(transactionId: String, registrationResponseJson: String): PasskeyRegistrationResult =
        PasskeyRegistrationResult.NotConfigured
    override suspend fun beginAuthentication(): PasskeyRequestOptions? = null
    override suspend fun finishAuthentication(transactionId: String, authenticationResponseJson: String): PasskeyAuthenticationResult =
        PasskeyAuthenticationResult.NotConfigured
}
