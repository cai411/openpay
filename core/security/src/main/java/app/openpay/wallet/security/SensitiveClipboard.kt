package app.openpay.wallet.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import java.util.UUID

/**
 * Copies only when explicitly asked by the user (after a second factor). The token lets the
 * caller clear our own clip without touching a clip the user copied afterwards. The copied
 * value is never retained by this class.
 */
class SensitiveClipboard(context: Context) {
    private val clipboard: ClipboardManager =
        context.applicationContext.getSystemService(ClipboardManager::class.java)

    fun copy(label: String, value: String): String? {
        if (value.isBlank()) return null
        val token = UUID.randomUUID().toString()
        val clip = ClipData.newPlainText(label, value)
        val extras = PersistableBundle().apply {
            putString(EXTRA_TOKEN, token)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clip.description.extras = extras
        clipboard.setPrimaryClip(clip)
        return token
    }

    /** Clears only when our token still owns the primary clip. */
    fun clearIfOwned(token: String): Boolean {
        val current = clipboard.primaryClip ?: return false
        if (current.description.extras?.getString(EXTRA_TOKEN) != token) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            clipboard.clearPrimaryClip()
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
        }
        return true
    }

    private companion object {
        const val EXTRA_TOKEN = "app.openpay.clipboard.token"
    }
}
