package app.openpay.wallet

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.openpay.wallet.designsystem.glass.LocalGlassTier
import app.openpay.wallet.designsystem.glass.LocalReduceMotion
import app.openpay.wallet.designsystem.glass.rememberGlassTier
import app.openpay.wallet.designsystem.glass.rememberReduceMotion
import app.openpay.wallet.designsystem.theme.OpenPayTheme
import app.openpay.wallet.feature.security.SecurityScreen
import app.openpay.wallet.feature.security.SecurityScreenState
import app.openpay.wallet.feature.wallet.AddEditScreen
import app.openpay.wallet.feature.wallet.CardDetailScreen
import app.openpay.wallet.feature.wallet.WalletScreen

internal sealed interface AppDestination {
    data object Wallet : AppDestination
    data object Add : AppDestination
    data class Detail(val cardId: String) : AppDestination
    data class Edit(val cardId: String) : AppDestination
    data object Security : AppDestination
}

private fun AppDestination.navigationDepth(): Int = when (this) {
    AppDestination.Wallet -> 0
    AppDestination.Add, AppDestination.Security, is AppDestination.Detail -> 1
    is AppDestination.Edit -> 2
}

/**
 * Drives the direction of the shared-axis transition. Returning from any pushed screen slides
 * backwards; opening a detail from add, or edit from detail, slides forwards.
 */
internal fun navigationForward(from: AppDestination, to: AppDestination): Boolean {
    if (to is AppDestination.Wallet) return false
    return to.navigationDepth() >= from.navigationDepth()
}

/**
 * Every destination owns a GlassScreen. That shell records its paper surface and quiet liquid
 * field and places the destination's floating liquid controls above that recording.
 */
@Composable
fun OpenPayApp(viewModel: OpenPayViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var destination by remember { mutableStateOf<AppDestination>(AppDestination.Wallet) }
    val tier = rememberGlassTier()
    val reduceMotion = rememberReduceMotion()

    // User switch controls the wallet home; CVV input, detail, add/edit and security are always secure.
    val secure = state.settings.secureFlag || state.locked || destination != AppDestination.Wallet
    ApplySecureFlag(secure)

    val navigateBack: () -> Unit = {
        destination = when (val current = destination) {
            is AppDestination.Edit -> AppDestination.Detail(current.cardId)
            is AppDestination.Detail -> AppDestination.Wallet
            AppDestination.Add, AppDestination.Security -> AppDestination.Wallet
            AppDestination.Wallet -> AppDestination.Wallet
        }
    }
    BackHandler(enabled = !state.locked && destination != AppDestination.Wallet) { navigateBack() }

    val enterEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val exitEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

    CompositionLocalProvider(
        LocalGlassTier provides tier,
        LocalReduceMotion provides reduceMotion,
    ) {
        OpenPayTheme {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (state.locked) Modifier.clearAndSetSemantics {} else Modifier),
                ) {
                    AnimatedContent(
                        targetState = destination,
                        transitionSpec = {
                            if (reduceMotion) {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                            } else {
                                val direction = if (navigationForward(initialState, targetState)) 1f else -1f
                                (
                                    slideInHorizontally(
                                        animationSpec = tween(380, easing = enterEasing),
                                    ) { fullWidth -> (fullWidth * 0.10f * direction).toInt() } +
                                        fadeIn(tween(durationMillis = 280, delayMillis = 40)) +
                                        scaleIn(
                                            initialScale = 0.975f,
                                            animationSpec = tween(380, easing = enterEasing),
                                        )
                                    ).togetherWith(
                                    slideOutHorizontally(
                                        animationSpec = tween(280, easing = exitEasing),
                                    ) { fullWidth -> (-fullWidth * 0.06f * direction).toInt() } +
                                        fadeOut(tween(durationMillis = 190)) +
                                        scaleOut(
                                            targetScale = 0.985f,
                                            animationSpec = tween(280, easing = exitEasing),
                                        ),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopStart,
                        label = "screen-transition",
                    ) { current ->
                        when (current) {
                            AppDestination.Wallet -> WalletScreen(
                                cards = state.cards,
                                catalog = viewModel.catalog,
                                resolver = viewModel.themeResolver,
                                offlineMode = state.settings.offlineMode,
                                customFaces = state.customFaces,
                                issuerArt = state.issuerArt,
                                onAddCard = { destination = AppDestination.Add },
                                onOpenCard = { id -> destination = AppDestination.Detail(id) },
                                onOpenSecurity = { destination = AppDestination.Security },
                            )
                            AppDestination.Add -> AddEditScreen(
                                initial = null,
                                catalog = viewModel.catalog,
                                resolver = viewModel.themeResolver,
                                initialCustomFaceBytes = null,
                                issuerArt = state.issuerArt,
                                onRecognize = { raw -> viewModel.recognizeCard(raw) },
                                onSave = { draft, faceBytes -> viewModel.saveCard(draft, faceBytes) },
                                onBack = { destination = AppDestination.Wallet },
                                onSaved = { id -> destination = AppDestination.Detail(id) },
                            )
                            is AppDestination.Edit -> {
                                val record = state.cards.firstOrNull { it.id == current.cardId }
                                if (record == null) {
                                    MissingCardRedirect { destination = AppDestination.Wallet }
                                } else {
                                    AddEditScreen(
                                        initial = record,
                                        catalog = viewModel.catalog,
                                        resolver = viewModel.themeResolver,
                                        initialCustomFaceBytes = record.customFaceId?.let(state.customFaces::get),
                                        issuerArt = state.issuerArt,
                                        onRecognize = { raw -> viewModel.recognizeCard(raw) },
                                        onSave = { draft, faceBytes -> viewModel.saveCard(draft, faceBytes) },
                                        onBack = { destination = AppDestination.Detail(record.id) },
                                        onSaved = { id -> destination = AppDestination.Detail(id) },
                                    )
                                }
                            }
                            is AppDestination.Detail -> {
                                val record = state.cards.firstOrNull { it.id == current.cardId }
                                if (record == null) {
                                    MissingCardRedirect { destination = AppDestination.Wallet }
                                } else {
                                    CardDetailScreen(
                                        card = record,
                                        catalog = viewModel.catalog,
                                        resolver = viewModel.themeResolver,
                                        customFaceBytes = record.customFaceId?.let(state.customFaces::get),
                                        issuerArtBytes = record.issuerId?.let(state.issuerArt::get),
                                        offlineMode = state.settings.offlineMode,
                                        biometricEnabled = state.settings.biometricUnlockEnabled,
                                        totpBound = state.totpBinding != null,
                                        clipboardRemainingSeconds = state.clipboardRemainingSeconds,
                                        onBack = { destination = AppDestination.Wallet },
                                        onEdit = { destination = AppDestination.Edit(record.id) },
                                        onDelete = { viewModel.deleteCard(record.id) },
                                        onAuthenticateBiometric = { viewModel.authenticateBiometric() },
                                        onVerifyTotp = { code -> viewModel.verifyTotpForSensitiveAction(code) },
                                        onCopyPan = { viewModel.copyPanAfterVerification(record.pan) },
                                        onLeave = { viewModel.clearClipboardNow() },
                                    )
                                }
                            }
                            AppDestination.Security -> {
                                val securityState = SecurityScreenState(
                                    settings = state.settings,
                                    passkey = state.passkey,
                                    totpBinding = state.totpBinding,
                                    totpSetup = state.totpSetup,
                                    totpNotice = state.totpNotice,
                                    passkeyNotice = state.passkeyNotice,
                                    biometricNotice = state.biometricNotice,
                                    privacyNotice = state.privacyNotice,
                                    totpClipboardRemainingSeconds = state.totpClipboardRemainingSeconds,
                                )
                                SecurityScreen(
                                    state = securityState,
                                    actions = viewModel,
                                    onBack = { destination = AppDestination.Wallet },
                                    onOpenWallet = { destination = AppDestination.Wallet },
                                )
                            }
                        }
                    }
                }
                // Drawn above the entire app shell. Content stays composed underneath so that a
                // system photo picker round-trip does not lose an in-progress edit. The overlay is
                // opaque, consumes touches, and underlying semantics are cleared while locked.
                if (state.locked) {
                    LockScreen(
                        state = state,
                        onUnlockPasskey = viewModel::unlockWithPasskey,
                        onUnlockBiometric = viewModel::unlockWithBiometric,
                        onUnlockTotp = viewModel::unlockWithTotp,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun MissingCardRedirect(onMissing: () -> Unit) {
    LaunchedEffect(Unit) { onMissing() }
}

@Composable
private fun ApplySecureFlag(enabled: Boolean) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    SideEffect {
        val window = activity?.window ?: return@SideEffect
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
