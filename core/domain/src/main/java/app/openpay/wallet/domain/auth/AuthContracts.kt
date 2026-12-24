package app.openpay.wallet.domain.auth

import app.openpay.wallet.model.AuthMethod
import app.openpay.wallet.model.AuthResult

/**
 * Application-level authentication gate. Implementations may be system Passkey, Android
 * BiometricPrompt, or a later pure-local policy; UI code only sees this contract.
 */
interface AuthProvider {
    val method: AuthMethod
    suspend fun isAvailable(): Boolean
    suspend fun authenticate(): AuthResult
}

data class PasskeyCreationOptions(
    val requestJson: String,
    val transactionId: String,
)

data class PasskeyRequestOptions(
    val requestJson: String,
    val transactionId: String,
)

sealed interface PasskeyRegistrationResult {
    data class Verified(val credentialId: String) : PasskeyRegistrationResult
    data class Rejected(val reason: String) : PasskeyRegistrationResult
    data object NotConfigured : PasskeyRegistrationResult
}

sealed interface PasskeyAuthenticationResult {
    data class Verified(val userName: String) : PasskeyAuthenticationResult
    data class Rejected(val reason: String) : PasskeyAuthenticationResult
    data object NotConfigured : PasskeyAuthenticationResult
}

/**
 * Relying-party operations. In production these calls belong on a server that owns challenges,
 * verifies WebAuthn signatures/origin/RP ID, and manages credential revocation.
 */
interface PasskeyBackend {
    suspend fun isConfigured(): Boolean
    suspend fun beginRegistration(userName: String, displayName: String): PasskeyCreationOptions?
    suspend fun finishRegistration(transactionId: String, registrationResponseJson: String): PasskeyRegistrationResult
    suspend fun beginAuthentication(): PasskeyRequestOptions?
    suspend fun finishAuthentication(transactionId: String, authenticationResponseJson: String): PasskeyAuthenticationResult
}

sealed interface PasskeyGatewayOutcome {
    data class Success(val responseJson: String) : PasskeyGatewayOutcome
    data object Cancelled : PasskeyGatewayOutcome
    data object Unavailable : PasskeyGatewayOutcome
    data class Failure(val reason: String) : PasskeyGatewayOutcome
}

/** Thin gateway over Credential Manager, kept separate so the orchestrator is JVM-testable. */
interface PasskeyGateway {
    suspend fun isAvailable(): Boolean
    suspend fun create(requestJson: String): PasskeyGatewayOutcome
    suspend fun get(requestJson: String): PasskeyGatewayOutcome
}

interface PasskeyManager : AuthProvider {
    suspend fun register(userName: String, displayName: String): PasskeyRegistrationResult
}
