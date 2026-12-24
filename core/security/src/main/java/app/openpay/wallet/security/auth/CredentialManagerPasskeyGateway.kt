package app.openpay.wallet.security.auth

import android.content.Context
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialException
import app.openpay.wallet.domain.auth.PasskeyGateway
import app.openpay.wallet.domain.auth.PasskeyGatewayOutcome
import kotlinx.coroutines.CancellationException

/**
 * Real Credential Manager gateway. It only talks to the system credential provider; WebAuthn
 * verification and private-key storage remain outside this app.
 */
class CredentialManagerPasskeyGateway(
    private val credentialManager: CredentialManager,
    private val activityContextProvider: () -> Context,
) : PasskeyGateway {

    override suspend fun isAvailable(): Boolean = true

    override suspend fun create(requestJson: String): PasskeyGatewayOutcome {
        return try {
            val response = credentialManager.createCredential(
                activityContextProvider(),
                CreatePublicKeyCredentialRequest(requestJson),
            )
            if (response is CreatePublicKeyCredentialResponse) {
                PasskeyGatewayOutcome.Success(response.registrationResponseJson)
            } else {
                PasskeyGatewayOutcome.Failure("通行密钥类型不受支持")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: CreateCredentialException) {
            mapCreateError(error)
        } catch (error: Exception) {
            PasskeyGatewayOutcome.Unavailable
        }
    }

    override suspend fun get(requestJson: String): PasskeyGatewayOutcome {
        return try {
            val request = GetCredentialRequest(
                listOf(GetPublicKeyCredentialOption(requestJson = requestJson)),
            )
            val response = credentialManager.getCredential(activityContextProvider(), request)
            val credential = response.credential
            if (credential is PublicKeyCredential) {
                PasskeyGatewayOutcome.Success(credential.authenticationResponseJson)
            } else {
                PasskeyGatewayOutcome.Failure("凭据类型不是通行密钥")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: GetCredentialException) {
            mapGetError(error)
        } catch (error: Exception) {
            PasskeyGatewayOutcome.Unavailable
        }
    }

    private fun mapCreateError(error: CreateCredentialException): PasskeyGatewayOutcome {
        val name = error.javaClass.simpleName
        return when {
            "Cancellation" in name || "Canceled" in name -> PasskeyGatewayOutcome.Cancelled
            "Unsupported" in name || "NoCreateOption" in name -> PasskeyGatewayOutcome.Unavailable
            else -> PasskeyGatewayOutcome.Failure("无法创建通行密钥")
        }
    }

    private fun mapGetError(error: GetCredentialException): PasskeyGatewayOutcome {
        val name = error.javaClass.simpleName
        return when {
            "Cancellation" in name || "Canceled" in name -> PasskeyGatewayOutcome.Cancelled
            "NoCredential" in name || "Unsupported" in name -> PasskeyGatewayOutcome.Unavailable
            else -> PasskeyGatewayOutcome.Failure("无法获取通行密钥")
        }
    }
}
