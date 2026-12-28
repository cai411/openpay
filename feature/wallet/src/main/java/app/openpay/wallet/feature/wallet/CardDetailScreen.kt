package app.openpay.wallet.feature.wallet

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.openpay.wallet.designsystem.card.CardFace
import app.openpay.wallet.designsystem.card.toFaceData
import app.openpay.wallet.designsystem.glass.GlassHairline
import app.openpay.wallet.designsystem.glass.ContentPanel
import app.openpay.wallet.designsystem.glass.GlassIconButton
import app.openpay.wallet.designsystem.glass.GlassScreen
import app.openpay.wallet.designsystem.glass.GlassTopBar
import app.openpay.wallet.designsystem.glass.glassBottomInset
import app.openpay.wallet.designsystem.glass.glassContentTopPadding
import app.openpay.wallet.designsystem.glass.GlassSurface
import app.openpay.wallet.designsystem.glass.OpenPayIconButton
import app.openpay.wallet.designsystem.glass.OpenPayPrimaryButton
import app.openpay.wallet.designsystem.glass.OpenPayTag
import app.openpay.wallet.designsystem.theme.OpenPayPalette
import app.openpay.wallet.domain.CardNumberFormatter
import app.openpay.wallet.domain.CardThemeResolver
import app.openpay.wallet.model.AuthResult
import app.openpay.wallet.model.CardCatalog
import app.openpay.wallet.model.CardRecord
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SensitiveAction { REVEAL, COPY }

@Composable
fun CardDetailScreen(
    card: CardRecord,
    catalog: CardCatalog,
    resolver: CardThemeResolver,
    customFaceBytes: ByteArray?,
    issuerArtBytes: ByteArray?,
    offlineMode: Boolean,
    biometricEnabled: Boolean,
    totpBound: Boolean,
    clipboardRemainingSeconds: Int?,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: suspend () -> Boolean,
    onAuthenticateBiometric: suspend () -> AuthResult,
    onVerifyTotp: suspend (String) -> Boolean,
    onCopyPan: () -> Unit,
    onLeave: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val lifecycleOwner = LocalLifecycleOwner.current
    var revealActive by remember { mutableStateOf(false) }
    var revealRemaining by remember { mutableIntStateOf(15) }
    var pendingAction by remember { mutableStateOf<SensitiveAction?>(null) }
    var showAuthDialog by remember { mutableStateOf(false) }
    var authBusy by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var totpCode by remember { mutableStateOf("") }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                revealActive = false
                revealRemaining = 15
                showAuthDialog = false
                pendingAction = null
                totpCode = ""
                authError = null
                showDeleteDialog = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            revealActive = false
            totpCode = ""
        }
    }

    DisposableEffect(Unit) {
        onDispose { onLeave() }
    }

    LaunchedEffect(revealActive) {
        if (!revealActive) {
            revealRemaining = 15
            return@LaunchedEffect
        }
        revealRemaining = 15
        while (revealRemaining > 0) {
            delay(1000)
            revealRemaining -= 1
        }
        if (revealActive) {
            revealActive = false
        }
        revealRemaining = 15
    }

    val finishVerification: () -> Unit = {
        val action = pendingAction
        showAuthDialog = false
        pendingAction = null
        totpCode = ""
        authError = null
        when (action) {
            SensitiveAction.REVEAL -> {
                revealRemaining = 15
                revealActive = true
            }
            SensitiveAction.COPY -> onCopyPan()
            null -> Unit
        }
    }

    val issuerName = card.issuerName?.takeIf { it.isNotBlank() }
        ?: catalog.issuer(card.issuerId)?.displayName
        ?: "未识别发卡行"
    val schemeName = catalog.scheme(card.schemeId)?.displayName ?: "未识别卡组织"
    val kindName = catalog.kind(card.kindId)?.displayName ?: "未分类卡种"
    val maskedNumber = CardNumberFormatter.maskedPan(card.pan)
    val fullNumber = CardNumberFormatter.groupDigits(card.pan)
    val fullExpiry = "%02d/%02d".format(card.expiryMonth, card.expiryYear % 100)

    GlassScreen(
        modifier = modifier,
        topBar = {
            GlassTopBar(
                onBack = onBack,
                actions = {
                    GlassIconButton(
                        icon = Icons.Outlined.Edit,
                        contentDescription = "编辑卡片",
                        onClick = onEdit,
                    )
                },
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = glassContentTopPadding(), bottom = glassBottomInset() + 32.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "卡片详情",
                    style = MaterialTheme.typography.displaySmall,
                    color = scheme.onBackground,
                )
                Text(
                    text = "敏感字段默认隐藏，二次验证后临时查看。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OpenPayTag(
                    text = if (offlineMode) "完全离线" else "按需联网",
                    color = if (offlineMode) OpenPayPalette.Positive else OpenPayPalette.AccentBlue,
                )
                OpenPayTag(text = "默认隐藏敏感信息", color = OpenPayPalette.AccentBlue)
            }
            Spacer(Modifier.height(14.dp))
            CardFace(
                data = card.toFaceData(),
                catalog = catalog,
                resolver = resolver,
                modifier = Modifier.padding(horizontal = 20.dp),
                customFaceBytes = customFaceBytes,
                issuerArtBytes = issuerArtBytes,
                revealSensitive = revealActive,
            )

        if (clipboardRemainingSeconds != null && clipboardRemainingSeconds > 0) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.secondaryContainer)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    tint = scheme.onSecondaryContainer,
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    text = "卡号已复制，${clipboardRemainingSeconds} 秒后自动清除剪贴板",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSecondaryContainer,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        ContentPanel(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Text(
                text = card.label.ifBlank { "$issuerName · 尾号 ${CardNumberFormatter.lastFour(card.pan)}" },
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(12.dp))
            DetailRow("卡号", if (revealActive) fullNumber else maskedNumber, mono = true)
            DetailRow("有效期", if (revealActive) fullExpiry else "••/••", mono = true)
            DetailRow("持卡人", card.holderName.ifBlank { "未填写" })
            DetailRow("发卡行 / 卡组织", "$issuerName · $schemeName")
            DetailRow("卡种", kindName)
            if (card.notes.isNotBlank()) DetailRow("备注", card.notes, last = true)
            if (revealActive) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "完整信息将在 $revealRemaining 秒后自动隐藏（离开页面或进入后台会立即隐藏）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.tertiary,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        OpenPayPrimaryButton(
            text = when {
                revealActive -> "立即隐藏敏感信息"
                else -> "查看完整卡号与有效期"
            },
            onClick = {
                if (revealActive) {
                    revealActive = false
                    revealRemaining = 15
                } else {
                    pendingAction = SensitiveAction.REVEAL
                    authError = null
                    totpCode = ""
                    showAuthDialog = true
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            icon = if (revealActive) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
        )
        Spacer(Modifier.height(8.dp))
        OpenPayPrimaryButton(
            text = "复制完整卡号（需二次验证）",
            onClick = {
                pendingAction = SensitiveAction.COPY
                authError = null
                totpCode = ""
                showAuthDialog = true
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            icon = Icons.Outlined.ContentCopy,
            filled = false,
        )
        Spacer(Modifier.height(8.dp))
        OpenPayPrimaryButton(
            text = "编辑卡片",
            onClick = onEdit,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            icon = Icons.Outlined.Edit,
            filled = false,
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(18.dp))
                .clickable(enabled = !deleting) { deleteError = null; showDeleteDialog = true }
                .padding(vertical = 13.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = null,
                tint = scheme.error,
                modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = "删除卡片",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.error,
            )
        }
        }
    }

    if (showAuthDialog) {
        val isCopy = pendingAction == SensitiveAction.COPY
        OpenPayDialog(onDismissRequest = {
            if (!authBusy) {
                showAuthDialog = false
                pendingAction = null
                totpCode = ""
                authError = null
            }
        }) {
            Text(
                text = if (isCopy) "确认复制卡号" else "查看完整信息",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "完整卡号与有效期属于敏感信息。请先通过系统生物识别或 Google Authenticator 二次验证。",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            if (authError != null) {
                Spacer(Modifier.height(8.dp))
                Text(authError!!, style = MaterialTheme.typography.bodySmall, color = scheme.error)
            }
            if (biometricEnabled) {
                Spacer(Modifier.height(14.dp))
                OpenPayPrimaryButton(
                    text = if (authBusy) "正在验证…" else "使用系统生物识别确认",
                    onClick = {
                        if (authBusy) return@OpenPayPrimaryButton
                        authBusy = true
                        authError = null
                        scope.launch {
                            val result = runCatching { onAuthenticateBiometric() }.getOrNull()
                            authBusy = false
                            when (result) {
                                is AuthResult.Success -> finishVerification()
                                AuthResult.Cancelled -> authError = null
                                AuthResult.NotAvailable -> authError = "此设备暂不可用高强度生物识别"
                                AuthResult.NotConfigured -> authError = "尚未配置生物识别解锁"
                                is AuthResult.Failed -> authError = result.userMessage
                                null -> authError = "系统验证未完成，请重试"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !authBusy,
                    icon = Icons.Outlined.Fingerprint,
                )
            }
            if (totpBound) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = if (biometricEnabled) "或输入 Google Authenticator 动态码" else "输入 Google Authenticator 动态码",
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                val fieldShape = RoundedCornerShape(16.dp)
                BasicTextField(
                    value = totpCode,
                    onValueChange = { raw ->
                        totpCode = raw.filter { it in '0'..'9' }.take(8)
                        authError = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !authBusy,
                    textStyle = TextStyle(
                        color = scheme.onSurface,
                        fontSize = 17.sp,
                        lineHeight = 23.sp,
                        letterSpacing = 3.sp,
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
                                .height(50.dp)
                                .clip(fieldShape)
                                .background(scheme.surfaceContainerLow)
                                .border(1.dp, scheme.outlineVariant, fieldShape)
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (totpCode.isEmpty()) {
                                Text(
                                    text = "6 位动态码",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                Spacer(Modifier.height(10.dp))
                OpenPayPrimaryButton(
                    text = if (authBusy) "正在校验…" else "验证动态码",
                    onClick = {
                        if (authBusy || totpCode.length !in 6..8) return@OpenPayPrimaryButton
                        authBusy = true
                        authError = null
                        val submitted = totpCode
                        scope.launch {
                            val ok = runCatching { onVerifyTotp(submitted) }.getOrDefault(false)
                            authBusy = false
                            if (ok) {
                                finishVerification()
                            } else {
                                authError = "动态码不正确或已使用，请等待下一个周期后重试"
                                totpCode = ""
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !authBusy && totpCode.length in 6..8,
                    filled = false,
                )
            }
            if (!biometricEnabled && !totpBound) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "尚未配置可用的二次验证因素。请先前往「安全与认证」启用系统生物识别，或绑定 Google Authenticator。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.tertiary,
                )
            }
            Spacer(Modifier.height(12.dp))
            OpenPayPrimaryButton(
                text = "取消",
                onClick = {
                    if (!authBusy) {
                        showAuthDialog = false
                        pendingAction = null
                        totpCode = ""
                        authError = null
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !authBusy,
                filled = false,
            )
        }
    }

    if (showDeleteDialog) {
        OpenPayDialog(onDismissRequest = { if (!deleting) showDeleteDialog = false }) {
            Text(
                text = "删除这张卡？",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "将从本机移除 ${card.label.ifBlank { "尾号 " + CardNumberFormatter.lastFour(card.pan) }} 的加密记录与自定义卡面。此操作不可恢复。",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            if (deleteError != null) {
                Spacer(Modifier.height(8.dp))
                Text(deleteError!!, style = MaterialTheme.typography.bodySmall, color = scheme.error)
            }
            Spacer(Modifier.height(16.dp))
            OpenPayDangerButton(
                text = if (deleting) "正在删除…" else "确认删除",
                enabled = !deleting,
                onClick = {
                    deleting = true
                    deleteError = null
                    scope.launch {
                        val ok = runCatching { onDelete() }.getOrDefault(false)
                        deleting = false
                        if (ok) {
                            showDeleteDialog = false
                            onBack()
                        } else {
                            deleteError = "删除失败，加密记录仍保留在本机，请重试。"
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OpenPayPrimaryButton(
                text = "取消",
                onClick = { if (!deleting) showDeleteDialog = false },
                modifier = Modifier.fillMaxWidth(),
                enabled = !deleting,
                filled = false,
            )
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    mono: Boolean = false,
    last: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                fadeIn(tween(260)) togetherWith fadeOut(tween(170))
            },
            label = "detail-value-crossfade",
        ) { displayedValue ->
            Text(
                text = displayedValue,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFeatureSettings = if (mono) "tnum" else null,
                    fontWeight = FontWeight.Medium,
                ),
                color = scheme.onSurface,
            )
        }
    }
    if (!last) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outlineVariant))
    }
}

@Composable
private fun OpenPayDialog(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 26.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(scheme.surface)
                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(20.dp))
                .padding(20.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun OpenPayDangerButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
            disabledContainerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.38f),
            disabledContentColor = MaterialTheme.colorScheme.onError.copy(alpha = 0.75f),
        ),
        modifier = modifier
            .height(52.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}
