package app.openpay.wallet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openpay.wallet.designsystem.glass.GlassHairline
import app.openpay.wallet.designsystem.glass.GlassSurface
import app.openpay.wallet.designsystem.glass.ContentPanel
import app.openpay.wallet.designsystem.glass.LiquidField
import app.openpay.wallet.designsystem.glass.OpenPayPrimaryButton
import app.openpay.wallet.designsystem.theme.OpenPayPalette
import kotlinx.coroutines.launch

@Composable
fun LockScreen(
    state: OpenPayUiState,
    onUnlockPasskey: suspend () -> Unit,
    onUnlockBiometric: suspend () -> Unit,
    onUnlockTotp: suspend (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    var code by remember { mutableStateOf("") }
    val settings = state.settings
    val useTotp = settings.totpUnlockEnabled && state.totpBinding != null
    val hasAnyFactor = settings.passkeyUnlockEnabled || settings.biometricUnlockEnabled || useTotp
    val passkeyPrimary = settings.passkeyUnlockEnabled
    val biometricPrimary = !passkeyPrimary && settings.biometricUnlockEnabled
    val totpPrimary = !passkeyPrimary && !biometricPrimary && useTotp

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background)
            .clickable(interactionSource = interactionSource, indication = null, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        LiquidField(Modifier.matchParentSize())
        if (!hasAnyFactor) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator(color = scheme.primary, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                Text("正在检查安全设置…", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            return@Box
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .clip(CircleShape)
                    .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = scheme.onPrimaryContainer,
                    modifier = Modifier.size(30.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "钱包已锁定",
                style = MaterialTheme.typography.headlineMedium,
                color = scheme.onBackground,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "验证身份后继续。卡片内容在你离开应用时已隐藏。",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))

            ContentPanel(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(18.dp),
            ) {
                if (settings.passkeyUnlockEnabled) {
                    OpenPayPrimaryButton(
                        text = if (state.lockBusy) "正在验证…" else "使用通行密钥解锁",
                        onClick = { if (!state.lockBusy) scope.launch { onUnlockPasskey() } },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.lockBusy && state.passkey.configured,
                        icon = Icons.Outlined.Key,
                        filled = passkeyPrimary,
                    )
                    if (!state.passkey.configured) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "通行密钥验证后端尚未配置，请使用其他已启用的方式。",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.tertiary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (settings.biometricUnlockEnabled) {
                    OpenPayPrimaryButton(
                        text = if (state.lockBusy) "正在验证…" else "使用系统生物识别解锁",
                        onClick = { if (!state.lockBusy) scope.launch { onUnlockBiometric() } },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.lockBusy,
                        icon = Icons.Outlined.Fingerprint,
                        filled = biometricPrimary,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (useTotp) {
                    if (settings.passkeyUnlockEnabled || settings.biometricUnlockEnabled) {
                        Text(
                            text = "或输入 Google Authenticator 动态码",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.Key, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(19.dp))
                            Text("Google Authenticator 动态码", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val fieldShape = RoundedCornerShape(16.dp)
                    BasicTextField(
                        value = code,
                        onValueChange = { raw -> code = raw.filter { it in '0'..'9' }.take(8) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !state.lockBusy,
                        textStyle = TextStyle(
                            color = scheme.onSurface,
                            fontSize = 20.sp,
                            lineHeight = 25.sp,
                            letterSpacing = 5.sp,
                        ),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done,
                            autoCorrectEnabled = false,
                        ),
                        cursorBrush = SolidColor(scheme.primary),
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .clip(fieldShape)
                                    .background(scheme.surfaceContainerLow)
                                    .border(1.dp, scheme.outlineVariant, fieldShape)
                                    .padding(horizontal = 15.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (code.isEmpty()) {
                                    Text("6 位动态码", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                                }
                                innerTextField()
                            }
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    OpenPayPrimaryButton(
                        text = if (state.lockBusy) "正在验证…" else "验证动态码解锁",
                        onClick = {
                            if (!state.lockBusy && code.length in 6..8) {
                                val submitted = code
                                scope.launch {
                                    onUnlockTotp(submitted)
                                    code = ""
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.lockBusy && code.length in 6..8,
                        icon = Icons.Outlined.Key,
                        filled = totpPrimary,
                    )
                }
                if (state.lockNotice != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = state.lockNotice,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "卡片密钥由 Android Keystore 保护 · 本地数据默认离线",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}
