package app.openpay.wallet.security.auth

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.openpay.wallet.domain.auth.AuthProvider
import app.openpay.wallet.model.AuthMethod
import app.openpay.wallet.model.AuthResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Local system-biometric gate backed by BiometricPrompt. The app's Keystore encryption keys are
 * not bound to this prompt; it is an application unlock / second-factor policy, by explicit design.
 */
class BiometricAuthProvider(private val activity: FragmentActivity) : AuthProvider {
    override val method: AuthMethod = AuthMethod.BIOMETRIC

    override suspend fun isAvailable(): Boolean {
        val manager = BiometricManager.from(activity)
        return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    override suspend fun authenticate(): AuthResult {
        if (!isAvailable()) return AuthResult.NotAvailable
        return withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { continuation ->
                val callback = object : BiometricPrompt.AuthenticationCallback() {
                    private var delivered = false

                    private fun deliver(result: AuthResult) {
                        if (delivered || !continuation.isActive) return
                        delivered = true
                        continuation.resume(result)
                    }

                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        deliver(AuthResult.Success(AuthMethod.BIOMETRIC))
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                            errorCode == BiometricPrompt.ERROR_CANCELED
                        deliver(if (cancelled) AuthResult.Cancelled else AuthResult.Failed("系统生物识别未完成"))
                    }

                    override fun onAuthenticationFailed() {
                        // A single non-matching finger does not end the prompt; let the user retry.
                    }
                }
                val prompt = BiometricPrompt(
                    activity,
                    ContextCompat.getMainExecutor(activity),
                    callback,
                )
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle("OpenPay 钱包")
                    .setSubtitle("验证身份以继续")
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    .setNegativeButtonText("取消")
                    .build()
                continuation.invokeOnCancellation { prompt.cancelAuthentication() }
                try {
                    prompt.authenticate(info)
                } catch (error: Exception) {
                    if (continuation.isActive) {
                        continuation.resume(AuthResult.Failed("无法启动系统生物识别"))
                    }
                }
            }
        }
    }
}
