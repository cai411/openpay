package app.openpay.wallet

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.viewModels
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity

class MainActivity : FragmentActivity() {
    private val viewModel: OpenPayViewModel by viewModels {
        OpenPayViewModel.factory((application as OpenPayApplication).container)
    }
    private var privacyOverlay: PrivacyShieldView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as OpenPayApplication
        app.container.attachActivity(this)
        viewModel.attachBiometric(this)

        // Draw behind the system bars; the light cold-mist palette needs dark system icons.
        @Suppress("DEPRECATION")
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val composeView = ComposeView(this).apply {
            setContent { OpenPayApp(viewModel = viewModel) }
        }
        setContentView(composeView)

        // A regular View overlay is toggled synchronously from the Activity lifecycle so the app
        // switcher thumbnail never depends on a Compose frame while the app is stopped.
        val contentRoot = findViewById<ViewGroup>(android.R.id.content)
        val overlay = PrivacyShieldView(this).apply { visibility = View.GONE }
        contentRoot.addView(overlay, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        privacyOverlay = overlay
    }

    override fun onResume() {
        super.onResume()
        privacyOverlay?.visibility = View.GONE
    }

    override fun onPause() {
        privacyOverlay?.visibility = View.VISIBLE
        super.onPause()
    }

    override fun onStop() {
        // Red line: ON_STOP wipes the CVV widget, clears clipboard and discards pending TOTP QR.
        viewModel.onAppBackgrounded()
        privacyOverlay?.visibility = View.VISIBLE
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) {
            (application as OpenPayApplication).container.attachActivity(null)
        }
        super.onDestroy()
    }
}
