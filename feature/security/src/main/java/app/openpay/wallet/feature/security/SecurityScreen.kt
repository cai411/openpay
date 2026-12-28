package app.openpay.wallet.feature.security

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.openpay.wallet.designsystem.glass.CopyableMessageText
import app.openpay.wallet.designsystem.glass.GlassHairline
import app.openpay.wallet.designsystem.glass.GlassSurface
import app.openpay.wallet.designsystem.glass.GlassNavigationBar
import app.openpay.wallet.designsystem.glass.GlassScreen
import app.openpay.wallet.designsystem.glass.GlassTab
import app.openpay.wallet.designsystem.glass.GlassTopBar
import app.openpay.wallet.designsystem.glass.OpenPayPrimaryButton
import app.openpay.wallet.designsystem.glass.glassBottomInset
import app.openpay.wallet.designsystem.glass.glassContentTopPadding
import app.openpay.wallet.designsystem.secure.QrCodeView
import app.openpay.wallet.designsystem.secure.decodeQrCode
import app.openpay.wallet.designsystem.theme.OpenPayPalette
import app.openpay.wallet.model.AuthResult
import app.openpay.wallet.model.PasskeyOutcome
import app.openpay.wallet.model.TotpSetup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class TotpPurpose { ROTATE, UNBIND }

@Composable
fun SecurityScreen(
    state: SecurityScreenState,
    actions: SecurityActions,
    onBack: () -> Unit = {},
    onOpenWallet: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Leaving the security page during a bind/rotate flow discards the pending secret and its
    // QR/manual-key copies from the UI state. A completed bind has nothing pending, so this is a no-op.
    DisposableEffect(actions) {
        onDispose { actions.cancelTotpSetup() }
    }
    var newIssuer by remember { mutableStateOf("OpenPay Wallet") }
    var newAccount by remember { mutableStateOf("本地钱包") }
    var importUri by remember { mutableStateOf("") }
    var importBusy by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }

    var setupCode by remember(state.totpSetup?.uri) { mutableStateOf("") }
    var setupBusy by remember { mutableStateOf(false) }
    var setupError by remember { mutableStateOf<String?>(null) }
    var setupCopyError by remember(state.totpSetup?.uri) { mutableStateOf<String?>(null) }

    var verifyPurpose by remember { mutableStateOf<TotpPurpose?>(null) }
    var verifyCode by remember { mutableStateOf("") }
    var verifyBusy by remember { mutableStateOf(false) }
    var verifyError by remember { mutableStateOf<String?>(null) }

    var passkeyBusy by remember { mutableStateOf(false) }
    var biometricBusy by remember { mutableStateOf(false) }

    val qrImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                importBusy = true
                importError = null
                val decoded = withContext(Dispatchers.IO) { decodeQrFromUri(context, uri) }
                if (decoded == null) {
                    importError = "未能从图片中识别到二维码，请换一张清晰的图片。"
                    importBusy = false
                    return@launch
                }
                val accepted = runCatching { actions.importTotpUri(decoded) }.getOrDefault(false)
                if (accepted) {
                    importUri = ""
                    importError = null
                } else {
                    importError = "二维码内容不是有效的 otpauth://totp/ 链接。"
                }
                importBusy = false
            }
        }
    }

    val effective = state.settings
    val scheme = MaterialTheme.colorScheme
    GlassScreen(
        modifier = modifier,
        topBar = {
            GlassTopBar(onBack = onBack)
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                GlassNavigationBar(
                    selected = GlassTab.SECURITY,
                    onWallet = onOpenWallet,
                    onSecurity = {},
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = glassContentTopPadding(), bottom = glassBottomInset() + 108.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "安全与认证",
                    style = MaterialTheme.typography.displaySmall,
                    color = scheme.onBackground,
                )
                Text(
                    text = "管理通行密钥、二次验证与本机隐私开关。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }

        Spacer(Modifier.height(18.dp))
        SectionTitle("登录与二次验证")
        PasskeyCard(state, actions, passkeyBusy) {
            passkeyBusy = true
            scope.launch {
                runCatching { actions.registerPasskey() }
                passkeyBusy = false
            }
        }
        Spacer(Modifier.height(16.dp))
        BiometricCard(
            state = state,
            busy = biometricBusy,
            onChange = { enabled ->
                if (enabled) {
                    biometricBusy = true
                    scope.launch {
                        actions.enableBiometric()
                        biometricBusy = false
                    }
                } else {
                    actions.disableBiometric()
                }
            },
        )

        Spacer(Modifier.height(16.dp))
        when {
            state.totpSetup != null -> TotpSetupWizard(
                setup = state.totpSetup,
                notice = state.totpNotice,
                code = setupCode,
                busy = setupBusy,
                error = setupError,
                copyRemainingSeconds = state.totpClipboardRemainingSeconds,
                copyError = setupCopyError,
                onCopy = {
                    if (!setupBusy) {
                        setupCopyError = if (actions.copyTotpSetupKey()) {
                            null
                        } else {
                            "未能复制密钥，请检查系统剪贴板权限后重试。"
                        }
                    }
                },
                onCodeChange = {
                    setupCode = it.filter { ch -> ch in '0'..'9' }.take(8)
                    setupError = null
                },
                onConfirm = {
                    if (!setupBusy && setupCode.length in 6..8) {
                        setupBusy = true
                        setupError = null
                        scope.launch {
                            val result = try {
                                actions.confirmTotpSetup(setupCode)
                            } catch (error: CancellationException) {
                                setupBusy = false
                                throw error
                            } catch (error: Exception) {
                                setupBusy = false
                                setupError = "校验时出现未预期异常（${error.javaClass.simpleName}），新密钥未写入，请重试；若仍失败请复制本提示。"
                                return@launch
                            }
                            setupBusy = false
                            when (result) {
                                TotpConfirmResult.Confirmed -> {
                                    setupCode = ""
                                    setupError = null
                                }
                                TotpConfirmResult.InvalidCode -> {
                                    setupError = "动态码不正确。请确认手机时间准确，并输入 Google Authenticator 当前显示的动态码。"
                                }
                                TotpConfirmResult.NoPending -> {
                                    setupError = "没有待确认的绑定，请重新生成或导入密钥。"
                                }
                                is TotpConfirmResult.Failed -> {
                                    setupError = "已输入正确的动态码，但加密保存失败（${result.diagnostic}）。新密钥未写入，可重试；若仍失败请复制本提示。"
                                }
                            }
                        }
                    }
                },
                onCancel = {
                    if (!setupBusy) {
                        actions.cancelTotpSetup()
                        setupCode = ""
                        setupError = null
                        setupCopyError = null
                    }
                },
            )
            state.totpBinding != null -> TotpBoundCard(
                state = state,
                onRotate = {
                    verifyPurpose = TotpPurpose.ROTATE
                    verifyCode = ""
                    verifyError = null
                },
                onUnbind = {
                    verifyPurpose = TotpPurpose.UNBIND
                    verifyCode = ""
                    verifyError = null
                },
            )
            else -> TotpUnboundCard(
                issuer = newIssuer,
                account = newAccount,
                onIssuerChange = { newIssuer = it.take(32) },
                onAccountChange = { newAccount = it.take(48) },
                onGenerate = {
                    actions.generateTotpSetup(
                        issuer = newIssuer.trim().ifBlank { "OpenPay Wallet" },
                        account = newAccount.trim().ifBlank { "本地钱包" },
                    )
                },
                importUri = importUri,
                onImportUriChange = {
                    importUri = it.take(512)
                    importError = null
                },
                onImportClick = {
                    val uri = importUri.trim()
                    if (uri.isNotEmpty() && !importBusy) {
                        importBusy = true
                        importError = null
                        scope.launch {
                            val ok = runCatching { actions.importTotpUri(uri) }.getOrDefault(false)
                            importBusy = false
                            if (ok) {
                                importUri = ""
                            } else {
                                importError = "无法解析该链接。请使用 otpauth://totp/ 链接，并确认只包含 TOTP。"
                            }
                        }
                    }
                },
                onPickQrImage = { qrImageLauncher.launch("image/*") },
                busy = importBusy,
                error = importError ?: state.totpNotice,
            )
        }

        Spacer(Modifier.height(24.dp))
        SectionTitle("隐私与系统保护")
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = OpenPayPalette.AccentBlue, modifier = Modifier.size(20.dp))
                Text("隐私开关", style = MaterialTheme.typography.titleLarge, color = OpenPayPalette.Ink)
            }
            Spacer(Modifier.height(8.dp))
            SettingSwitchRow(
                title = "完全离线模式",
                description = if (effective.offlineMode) "已开启：应用不会发起任何网络请求。"
                else "已关闭：应用仍只在你主动开启下面选项时联网。",
                checked = effective.offlineMode,
                enabled = true,
                onCheckedChange = actions::setOfflineMode,
            )
            SettingDivider()
            SettingSwitchRow(
                title = "BIN 识别查询",
                description = if (effective.offlineMode) "完全离线开启时不可用。开启后仅发送卡号前 6~8 位，失败自动回退本地规则。"
                else "仅发送卡号前 6~8 位数字用于查询卡组织、卡类型与发卡行；失败自动回退本地规则。",
                checked = effective.binNetworkAllowed,
                enabled = !effective.offlineMode,
                onCheckedChange = actions::setBinLookupEnabled,
            )
            SettingDivider()
            SettingSwitchRow(
                title = "在线发卡行卡面",
                description = if (effective.offlineMode) "完全离线开启时不可用。离线仍可显示已缓存的公开卡面与本地 JSON 主题。"
                else "仅发送已识别的发卡行 ID，拉取公开卡面图片；7 天缓存、超时或失败时回退 JSON 主题。",
                checked = effective.artNetworkAllowed,
                enabled = !effective.offlineMode,
                onCheckedChange = actions::setIssuerArtEnabled,
            )
            SettingDivider()
            SettingSwitchRow(
                title = "防截屏与最近任务预览（FLAG_SECURE）",
                description = "敏感页面（CVV 输入、卡片详情、TOTP 绑定、安全设置）始终强制开启，不受此开关影响。建议保持开启。",
                checked = effective.secureFlag,
                enabled = true,
                onCheckedChange = actions::setSecureFlag,
            )
            if (effective.artNetworkAllowed) {
                Spacer(Modifier.height(6.dp))
                OpenPayPrimaryButton(
                    text = "清除已缓存的公开卡面",
                    onClick = actions::clearArtCache,
                    modifier = Modifier.fillMaxWidth(),
                    filled = false,
                )
            }
            state.privacyNotice?.let { notice ->
                Spacer(Modifier.height(8.dp))
                CopyableMessageText(text = notice, color = OpenPayPalette.Muted)
            }
        }

        Spacer(Modifier.height(12.dp))
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = OpenPayPalette.Positive, modifier = Modifier.size(18.dp))
                Text("安全边界", style = MaterialTheme.typography.titleMedium, color = OpenPayPalette.Ink)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "• CVV 只存在于 CVV 输入组件的内存缓冲区，松开遮蔽区仅恢复遮挡；离开页面、进入后台/锁屏或手动清空即清零；不会进入表单、网络或存储。\n" +
                    "• 完整卡号、有效期、备注与自定义卡面由 Android Keystore 中不可导出的 AES-256-GCM 密钥加密；数据库只保存随机 ID 与密文。\n" +
                    "• Passkey 凭证由系统 Credential Provider 管理，应用只拿到 WebAuthn 响应；应用加密密钥由 Android Keystore 独立管理。\n" +
                    "• TOTP 密钥使用独立 Keystore 别名加密；绑定前必须通过动态码校验。解绑会删除密文与别名。",
                style = MaterialTheme.typography.bodySmall,
                color = OpenPayPalette.InkSoft,
                lineHeight = 19.sp,
            )
        }
        }
    }

    val purpose = verifyPurpose
    if (purpose != null) {
        OpenPayDialog(
            onDismissRequest = { if (!verifyBusy) { verifyPurpose = null; verifyCode = ""; verifyError = null } },
        ) {
            Text(
                text = if (purpose == TotpPurpose.ROTATE) "验证当前动态码以轮换" else "验证当前动态码以解绑",
                style = MaterialTheme.typography.titleLarge,
                color = OpenPayPalette.Ink,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (purpose == TotpPurpose.ROTATE)
                    "轮换会生成全新的密钥。输入当前 Google Authenticator 中的动态码后，再扫描新二维码完成校验；新校验通过前旧密钥保持有效。"
                else "解绑会删除本机保存的 TOTP 密文与加密密钥。请先输入当前动态码确认是你本人操作。",
                style = MaterialTheme.typography.bodyMedium,
                color = OpenPayPalette.InkSoft,
            )
            Spacer(Modifier.height(12.dp))
            TotpCodeField(
                value = verifyCode,
                onValueChange = {
                    verifyCode = it.filter { ch -> ch in '0'..'9' }.take(8)
                    verifyError = null
                },
                enabled = !verifyBusy,
                placeholder = "当前动态码",
            )
            verifyError?.let { error ->
                Spacer(Modifier.height(6.dp))
                CopyableMessageText(text = error, color = OpenPayPalette.Danger)
            }
            Spacer(Modifier.height(14.dp))
            OpenPayPrimaryButton(
                text = if (verifyBusy) "正在校验…" else if (purpose == TotpPurpose.ROTATE) "验证并生成新密钥" else "验证并解绑",
                onClick = {
                    if (!verifyBusy && verifyCode.length in 6..8) {
                        verifyBusy = true
                        verifyError = null
                        val submitted = verifyCode
                        scope.launch {
                            val ok = runCatching {
                                if (purpose == TotpPurpose.ROTATE) actions.rotateTotpWithCurrentCode(submitted)
                                else actions.unbindTotpWithCurrentCode(submitted)
                            }.getOrDefault(false)
                            verifyBusy = false
                            if (ok) {
                                verifyPurpose = null
                                verifyCode = ""
                                setupCode = ""
                                setupError = null
                            } else {
                                verifyError = "动态码不正确或已使用。请等待下一个 30 秒周期后重试。"
                                verifyCode = ""
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !verifyBusy && verifyCode.length in 6..8,
            )
            Spacer(Modifier.height(8.dp))
            OpenPayPrimaryButton(
                text = "取消",
                onClick = { if (!verifyBusy) { verifyPurpose = null; verifyCode = ""; verifyError = null } },
                modifier = Modifier.fillMaxWidth(),
                enabled = !verifyBusy,
                filled = false,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = OpenPayPalette.InkSoft,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
}

@Composable
private fun SectionHeader(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, trailing: String? = null, trailingColor: Color = OpenPayPalette.Positive) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = OpenPayPalette.AccentBlue, modifier = Modifier.size(20.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, color = OpenPayPalette.Ink)
        }
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = trailingColor)
        }
    }
}

@Composable
private fun PasskeyCard(
    state: SecurityScreenState,
    actions: SecurityActions,
    busy: Boolean,
    onRegister: () -> Unit,
) {
    val passkey = state.passkey
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(18.dp),
    ) {
        SectionHeader(
            icon = Icons.Outlined.Key,
            title = "通行密钥（Passkey）",
            trailing = when {
                !passkey.configured -> "待配置"
                passkey.registered -> "已启用"
                else -> "可创建"
            },
            trailingColor = if (passkey.configured && passkey.registered) OpenPayPalette.Positive else OpenPayPalette.Warning,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "使用系统 Credential Manager 创建并验证通行密钥，私钥只保存在系统凭证提供器（如 Google 密码管理工具）中，应用无法导出。",
            style = MaterialTheme.typography.bodySmall,
            color = OpenPayPalette.InkSoft,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "应用内卡片与 TOTP 加密密钥由 Android Keystore System 另行管理，与 Passkey 凭证互相独立。",
            style = MaterialTheme.typography.bodySmall,
            color = OpenPayPalette.Muted,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(12.dp))
        when {
            !passkey.configured -> {
                Text(
                    text = "当前构建尚未接入依赖方验证后端（PasskeyBackend）。为避免伪造登录，创建与登录保持禁用；在 AppContainer 中注入实现后即可启用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenPayPalette.Warning,
                    lineHeight = 18.sp,
                )
                Spacer(Modifier.height(10.dp))
                OpenPayPrimaryButton(
                    text = "待配置验证后端",
                    onClick = {},
                    modifier = Modifier.fillMaxWidth(),
                    enabled = false,
                    filled = false,
                )
            }
            passkey.registered -> {
                OpenPayPrimaryButton(
                    text = "停用本机通行密钥登录",
                    onClick = actions::disablePasskey,
                    modifier = Modifier.fillMaxWidth(),
                    filled = false,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "这里只关闭应用内的登录入口，不会删除系统通行密钥管理器中的凭证；如需删除请前往系统设置。",
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenPayPalette.Muted,
                )
            }
            else -> {
                OpenPayPrimaryButton(
                    text = if (busy) "正在创建通行密钥…" else "创建通行密钥并启用登录",
                    onClick = onRegister,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    icon = Icons.Outlined.Key,
                )
            }
        }
        state.passkeyNotice?.let { notice ->
            Spacer(Modifier.height(8.dp))
            CopyableMessageText(text = notice, color = OpenPayPalette.Muted)
        }
    }
}

@Composable
private fun BiometricCard(
    state: SecurityScreenState,
    busy: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val enabled = state.settings.biometricUnlockEnabled
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(18.dp),
    ) {
        SectionHeader(
            icon = Icons.Outlined.Fingerprint,
            title = "系统生物识别",
            trailing = if (enabled) "已启用" else "未启用",
            trailingColor = if (enabled) OpenPayPalette.Positive else OpenPayPalette.Muted,
        )
        Spacer(Modifier.height(8.dp))
        SettingSwitchRow(
            title = "用于应用解锁与敏感操作确认",
            description = "使用 Android BiometricPrompt 的 BIOMETRIC_STRONG。启用时先完成一次真实验证；它只是应用层解锁闸门，不会导出或绑定 Keystore 密钥。",
            checked = enabled,
            enabled = !busy,
            onCheckedChange = onChange,
        )
        state.biometricNotice?.let { notice ->
            Spacer(Modifier.height(6.dp))
            CopyableMessageText(text = notice, color = OpenPayPalette.Muted)
        }
    }
}

@Composable
private fun TotpUnboundCard(
    issuer: String,
    account: String,
    onIssuerChange: (String) -> Unit,
    onAccountChange: (String) -> Unit,
    onGenerate: () -> Unit,
    importUri: String,
    onImportUriChange: (String) -> Unit,
    onImportClick: () -> Unit,
    onPickQrImage: () -> Unit,
    busy: Boolean,
    error: String?,
) {
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(18.dp),
    ) {
        SectionHeader(
            icon = Icons.Outlined.Key,
            title = "Google Authenticator（TOTP）",
            trailing = "未绑定",
            trailingColor = OpenPayPalette.Muted,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "生成全新密钥或导入已有的 otpauth://totp/ 密钥，绑定到 Google Authenticator。动态码用于解锁与敏感操作二次验证；未通过校验的密钥不会写入磁盘。",
            style = MaterialTheme.typography.bodySmall,
            color = OpenPayPalette.InkSoft,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(14.dp))
        Text("生成新密钥", style = MaterialTheme.typography.labelLarge, color = OpenPayPalette.InkSoft)
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallInputField(
                value = issuer,
                onValueChange = onIssuerChange,
                placeholder = "签发方（如 OpenPay）",
                modifier = Modifier.weight(1f),
                enabled = !busy,
            )
            SmallInputField(
                value = account,
                onValueChange = onAccountChange,
                placeholder = "账号标签",
                modifier = Modifier.weight(1f),
                enabled = !busy,
            )
        }
        Spacer(Modifier.height(8.dp))
        OpenPayPrimaryButton(
            text = "生成绑定二维码",
            onClick = onGenerate,
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            icon = Icons.Outlined.Key,
        )
        Spacer(Modifier.height(14.dp))
        Text("导入已有密钥", style = MaterialTheme.typography.labelLarge, color = OpenPayPalette.InkSoft)
        Spacer(Modifier.height(6.dp))
        SmallInputField(
            value = importUri,
            onValueChange = onImportUriChange,
            placeholder = "粘贴 otpauth://totp/... 链接",
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        OpenPayPrimaryButton(
            text = if (busy) "正在解析…" else "解析并预览二维码",
            onClick = onImportClick,
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy && importUri.isNotBlank(),
            filled = false,
            icon = Icons.Outlined.Key,
        )
        Spacer(Modifier.height(8.dp))
        OpenPayPrimaryButton(
            text = "从二维码图片识别（系统照片选择器）",
            onClick = onPickQrImage,
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            filled = false,
            icon = Icons.Outlined.Image,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "图片仅在本机内存中解码，不申请相机或相册权限，也不会保留原图。",
            style = MaterialTheme.typography.bodySmall,
            color = OpenPayPalette.Muted,
        )
        error?.let {
            Spacer(Modifier.height(8.dp))
            CopyableMessageText(text = it, color = OpenPayPalette.Warning)
        }
    }
}

@Composable
private fun TotpBoundCard(
    state: SecurityScreenState,
    onRotate: () -> Unit,
    onUnbind: () -> Unit,
) {
    val binding = state.totpBinding ?: return
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(18.dp),
    ) {
        SectionHeader(
            icon = Icons.Outlined.CheckCircle,
            title = "Google Authenticator（TOTP）",
            trailing = "已绑定",
            trailingColor = OpenPayPalette.Positive,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "${binding.issuer} · ${binding.account}",
            style = MaterialTheme.typography.titleMedium,
            color = OpenPayPalette.Ink,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "密钥以独立 Keystore 别名加密保存在本机密文中，不在界面或日志中展示。动态码用于解锁、敏感信息二次确认，以及轮换与解绑前的身份校验；同一时间步只接受一次。",
            style = MaterialTheme.typography.bodySmall,
            color = OpenPayPalette.InkSoft,
            lineHeight = 18.sp,
        )
        state.totpNotice?.let { notice ->
            Spacer(Modifier.height(8.dp))
            CopyableMessageText(text = notice, color = OpenPayPalette.Muted)
        }
        Spacer(Modifier.height(14.dp))
        OpenPayPrimaryButton(
            text = "轮换密钥（需验证当前动态码）",
            onClick = onRotate,
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Outlined.RestartAlt,
            filled = false,
        )
        Spacer(Modifier.height(8.dp))
        OpenPayPrimaryButton(
            text = "解绑 Google Authenticator（需验证当前动态码）",
            onClick = onUnbind,
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Outlined.Lock,
            filled = false,
        )
    }
}

@Composable
private fun TotpSetupWizard(
    setup: TotpSetup,
    notice: String?,
    code: String,
    busy: Boolean,
    error: String?,
    copyRemainingSeconds: Int?,
    copyError: String?,
    onCopy: () -> Unit,
    onCodeChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(18.dp),
    ) {
        SectionHeader(
            icon = Icons.Outlined.Key,
            title = "绑定 Google Authenticator",
            trailing = "待校验",
            trailingColor = OpenPayPalette.Warning,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "${setup.issuer} · ${setup.account}",
            style = MaterialTheme.typography.titleMedium,
            color = OpenPayPalette.Ink,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "在 Google Authenticator 中选择「输入设置密钥」或「扫描二维码」，然后输入生成的 6 位动态码完成绑定。此页面已强制防截屏。",
            style = MaterialTheme.typography.bodySmall,
            color = OpenPayPalette.InkSoft,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White)
                .border(1.dp, Color(0xFFE0EAF4), RoundedCornerShape(20.dp))
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            QrCodeView(
                content = setup.uri,
                modifier = Modifier.size(220.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "无法扫码时手动输入密钥",
            style = MaterialTheme.typography.labelMedium,
            color = OpenPayPalette.InkSoft,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = setup.manualKey.chunked(4).joinToString(" "),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = OpenPayPalette.Ink,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "算法 SHA1 · 6 位 · 30 秒周期（根据导入配置自动适配）。请勿向他人展示此密钥；点击复制后 30 秒自动清除，离开页面或进入后台也会立即清除。",
            style = MaterialTheme.typography.bodySmall,
            color = OpenPayPalette.Muted,
        )
        Spacer(Modifier.height(10.dp))
        OpenPayPrimaryButton(
            text = if (copyRemainingSeconds != null && copyRemainingSeconds > 0) {
                "已复制 · ${copyRemainingSeconds} 秒后自动清除"
            } else {
                "一键复制手动密钥"
            },
            onClick = onCopy,
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            icon = Icons.Outlined.Key,
            filled = false,
        )
        if (copyError != null) {
            Spacer(Modifier.height(6.dp))
            CopyableMessageText(text = copyError, color = OpenPayPalette.Danger)
        }
        Spacer(Modifier.height(14.dp))
        TotpCodeField(
            value = code,
            onValueChange = onCodeChange,
            enabled = !busy,
            placeholder = "输入动态码完成校验",
        )
        if (error != null) {
            Spacer(Modifier.height(6.dp))
            CopyableMessageText(text = error, color = OpenPayPalette.Danger)
        } else if (notice != null) {
            Spacer(Modifier.height(6.dp))
            CopyableMessageText(text = notice, color = OpenPayPalette.Muted)
        }
        Spacer(Modifier.height(12.dp))
        OpenPayPrimaryButton(
            text = if (busy) "正在校验并加密保存…" else "验证动态码并完成绑定",
            onClick = onConfirm,
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy && code.length in 6..8,
            icon = Icons.Outlined.CheckCircle,
        )
        Spacer(Modifier.height(8.dp))
        OpenPayPrimaryButton(
            text = "取消并清除临时密钥",
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            filled = false,
        )
    }
}

@Composable
private fun TotpCodeField(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    placeholder: String,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = enabled,
        textStyle = TextStyle(
            color = scheme.onSurface,
            fontSize = 19.sp,
            lineHeight = 24.sp,
            letterSpacing = 4.sp,
            fontWeight = FontWeight.Medium,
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
                    .height(52.dp)
                    .clip(shape)
                    .background(scheme.surfaceContainerLow)
                    .border(1.dp, scheme.outlineVariant, shape)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun SmallInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = singleLine,
        enabled = enabled,
        textStyle = TextStyle(color = scheme.onSurface, fontSize = 14.sp, lineHeight = 20.sp),
        cursorBrush = SolidColor(scheme.primary),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(shape)
                    .background(scheme.surfaceContainerLow)
                    .border(1.dp, scheme.outlineVariant, shape)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                lineHeight = 18.sp,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = scheme.onPrimary,
                checkedTrackColor = scheme.primary,
                uncheckedThumbColor = scheme.outline,
                uncheckedTrackColor = scheme.surfaceContainerHighest,
                uncheckedBorderColor = scheme.outline,
            ),
        )
    }
}

@Composable
private fun SettingDivider() {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(scheme.outlineVariant),
    )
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

private fun decodeQrFromUri(context: Context, uri: Uri): String? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1024 || bounds.outHeight / (sample * 2) >= 1024) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap: Bitmap? = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
        if (bitmap == null) return null
        try {
            decodeQrCode(bitmap)
        } finally {
            bitmap.recycle()
        }
    } catch (error: Exception) {
        null
    }
}
