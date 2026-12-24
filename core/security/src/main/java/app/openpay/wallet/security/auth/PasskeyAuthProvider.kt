package app.openpay.wallet.security.auth

import app.openpay.wallet.domain.auth.PasskeyBackend
import app.openpay.wallet.domain.auth.PasskeyGateway
import app.openpay.wallet.domain.auth.PasskeyGatewayOutcome
import app.openpay.wallet.domain.auth.PasskeyAuthenticationResult
import app.openpay.wallet.domain.auth.PasskeyManager
import app.openpay.wallet.domain.auth.PasskeyRegistrationResult
import app.openpay.wallet.model.AuthMethod
import app.openpay.wallet.model.AuthResult
import kotlinx.coroutines.CancellationException

/**
 * Orchestrates system Passkey UI (through [PasskeyGateway]) with relying-party verification
 * (through [PasskeyBackend]). Without a configured backend no authentication can succeed.
 */
class PasskeyAuthProvider(
    private val backend: PasskeyBackend,
    private val gateway: PasskeyGateway,
) : PasskeyManager {
    override val method: AuthMethod = AuthMethod.PASSKEY

    override suspend fun isAvailable(): Boolean =
        runCatching { backend.isConfigured() && gateway.isAvailable() }.getOrDefault(false)

    override suspend fun register(userName: String, displayName: String): PasskeyRegistrationResult {
        return try {
            if (!backend.isConfigured()) return PasskeyRegistrationResult.NotConfigured
            if (!gateway.isAvailable()) return PasskeyRegistrationResult.Rejected("当前设备不支持通行密钥")
            val options = backend.beginRegistration(userName, displayName)
                ?: return PasskeyRegistrationResult.NotConfigured
            return when (val outcome = gateway.create(options.requestJson)) {
                is PasskeyGatewayOutcome.Success ->
                    backend.finishRegistration(options.transactionId, outcome.responseJson)
                PasskeyGatewayOutcome.Cancelled -> PasskeyRegistrationResult.Rejected("已取消创建通行密钥")
                PasskeyGatewayOutcome.Unavailable -> PasskeyRegistrationResult.Rejected("系统凭证提供器不可用")
                is PasskeyGatewayOutcome.Failure -> PasskeyRegistrationResult.Rejected("无法创建通行密钥")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            PasskeyRegistrationResult.Rejected("通行密钥服务暂不可用")
        }
    }

    override suspend fun authenticate(): AuthResult {
        return try {
            if (!backend.isConfigured()) return AuthResult.NotConfigured
            if (!gateway.isAvailable()) return AuthResult.NotAvailable
            val options = backend.beginAuthentication() ?: return AuthResult.NotConfigured
            return when (val outcome = gateway.get(options.requestJson)) {
                is PasskeyGatewayOutcome.Success -> {
                    when (val verified = backend.finishAuthentication(options.transactionId, outcome.responseJson)) {
                        is PasskeyAuthenticationResult.Verified -> AuthResult.Success(AuthMethod.PASSKEY)
                        is PasskeyAuthenticationResult.Rejected -> AuthResult.Failed("通行密钥验证未通过")
                        PasskeyAuthenticationResult.NotConfigured -> AuthResult.NotConfigured
                    }
                }
                PasskeyGatewayOutcome.Cancelled -> AuthResult.Cancelled
                PasskeyGatewayOutcome.Unavailable -> AuthResult.NotAvailable
                is PasskeyGatewayOutcome.Failure -> AuthResult.Failed("系统凭证服务暂不可用")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AuthResult.Failed("通行密钥服务暂不可用")
        }
    }
}
