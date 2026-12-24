package app.openpay.wallet

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.openpay.wallet.designsystem.glass.GlassSurface
import app.openpay.wallet.designsystem.glass.LiquidBackground
import app.openpay.wallet.designsystem.glass.LocalGlassTier
import app.openpay.wallet.designsystem.glass.LocalHazeState
import app.openpay.wallet.designsystem.glass.rememberGlassTier
import app.openpay.wallet.designsystem.theme.OpenPayPalette
import app.openpay.wallet.designsystem.theme.OpenPayTheme
import app.openpay.wallet.feature.security.SecurityScreen
import app.openpay.wallet.feature.security.SecurityScreenState
import app.openpay.wallet.feature.wallet.AddEditScreen
import app.openpay.wallet.feature.wallet.CardDetailScreen
import app.openpay.wallet.feature.wallet.WalletScreen
import dev.chrisbanes.haze.rememberHazeState

private sealed interface AppDestination {
    data object Wallet : AppDestination
    data object Add : AppDestination
    data class Detail(val cardId: String) : AppDestination
    data class Edit(val cardId: String) : AppDestination
    data object Security : AppDestination
}

@Composable
fun OpenPayApp(viewModel: OpenPayViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var destination by remember { mutableStateOf<AppDestination>(AppDestination.Wallet) }
    val hazeState = rememberHazeState()
    val tier = rememberGlassTier()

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

    CompositionLocalProvider(
        LocalHazeState provides hazeState,
        LocalGlassTier provides tier,
    ) {
        OpenPayTheme {
            LiquidBackground(hazeState = hazeState) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .then(if (state.locked) Modifier.clearAndSetSemantics {} else Modifier),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        when (val current = destination) {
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
                                    )
                                }
                        }
                    }
                    if (destination == AppDestination.Wallet || destination == AppDestination.Security) {
                        OpenPayBottomBar(
                            current = destination,
                            onWallet = { destination = AppDestination.Wallet },
                            onAdd = { destination = AppDestination.Add },
                            onSecurity = { destination = AppDestination.Security },
                        )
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
private fun OpenPayBottomBar(
    current: AppDestination,
    onWallet: () -> Unit,
    onAdd: () -> Unit,
    onSecurity: () -> Unit,
) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomEnd = 0.dp, bottomStart = 0.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            BottomBarItem(
                icon = Icons.Outlined.CreditCard,
                label = "卡包",
                selected = current == AppDestination.Wallet,
                onClick = onWallet,
                modifier = Modifier.weight(1f),
            )
            BottomBarItem(
                icon = Icons.Rounded.Add,
                label = "添加",
                selected = false,
                accent = true,
                onClick = onAdd,
                modifier = Modifier.weight(1f),
            )
            BottomBarItem(
                icon = Icons.Outlined.Shield,
                label = "安全",
                selected = current == AppDestination.Security,
                onClick = onSecurity,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun RowScope.BottomBarItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(
                    when {
                        selected -> OpenPayPalette.Ink
                        accent -> Color.White.copy(alpha = 0.62f)
                        else -> Color.Transparent
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = when {
                    selected -> Color.White
                    accent -> OpenPayPalette.Ink
                    else -> OpenPayPalette.InkSoft
                },
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) OpenPayPalette.Ink else OpenPayPalette.InkSoft,
        )
    }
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
