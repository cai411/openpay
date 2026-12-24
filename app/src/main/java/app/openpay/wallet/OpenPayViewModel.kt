package app.openpay.wallet

import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.openpay.wallet.domain.CardIdentifier
import app.openpay.wallet.domain.CardNumberFormatter
import app.openpay.wallet.domain.CardValidator
import app.openpay.wallet.domain.ExpiryValidator
import app.openpay.wallet.domain.OtpAuthUri
import app.openpay.wallet.domain.Totp
import app.openpay.wallet.domain.TotpConfig
import app.openpay.wallet.domain.TotpVerifier
import app.openpay.wallet.domain.auth.AuthProvider
import app.openpay.wallet.domain.auth.PasskeyAuthenticationResult
import app.openpay.wallet.domain.auth.PasskeyRegistrationResult
import app.openpay.wallet.feature.security.SecurityActions
import app.openpay.wallet.feature.security.TotpConfirmResult
import app.openpay.wallet.model.AppSettings
import app.openpay.wallet.model.AuthMethod
import app.openpay.wallet.model.AuthResult
import app.openpay.wallet.model.CardDraft
import app.openpay.wallet.model.CardRecord
import app.openpay.wallet.model.CardSaveResult
import app.openpay.wallet.model.PasskeyCredentialSummary
import app.openpay.wallet.model.PasskeyOutcome
import app.openpay.wallet.model.TotpBindingInfo
import app.openpay.wallet.model.TotpSetup
import app.openpay.wallet.security.auth.BiometricAuthProvider
import app.openpay.wallet.security.crypto.VaultAccessException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

private const val DEFAULT_USER_NAME = "openpay-local"
private const val SAVE_LOG_TAG = "OpenPayWallet"

private enum class CardSaveStage { FACE, CARD }
private enum class ClipboardOwner { PAN, TOTP_SETUP }

private fun errorClassChain(error: Throwable): String {
    val names = mutableListOf<String>()
    val seen = mutableListOf<Throwable>()
    var current: Throwable? = error
    while (current != null && names.size < 4 && seen.none { it === current }) {
        seen += current
        names += current.javaClass.simpleName.ifBlank { "Throwable" }
        current = current.cause
    }
    return names.joinToString(" ← ")
}

private fun cardSaveFailure(stage: CardSaveStage, error: Throwable): String {
    val diagnostic = errorClassChain(error)
    val chain = generateSequence(error) { it.cause }.take(4).toList()
    val target = if (stage == CardSaveStage.FACE) "自定义卡面" else "卡片信息"
    return when {
        chain.any { it is VaultAccessException } ->
            "${target}加密失败（密钥库异常：$diagnostic）。卡片信息未写入；请确认系统锁屏与安全设置未变更后重试。"
        chain.any { it is SQLiteException } ->
            "本地加密数据库写入失败（$diagnostic）。卡片信息未写入；请检查设备存储空间与数据库文件后重试。"
        chain.any { it is SecurityException } ->
            "系统拒绝了本地存储或密钥访问（$diagnostic）。卡片信息未写入；请检查应用存储权限与设备安全设置后重试。"
        chain.any { it is IOException } ->
            "${target}写入本地私有目录失败（$diagnostic）。卡片信息未写入；请检查设备可用存储空间后重试。"
        stage == CardSaveStage.FACE && chain.any { it is IllegalArgumentException || it is IllegalStateException } ->
            "自定义卡面无法保存（$diagnostic，可能图片过大或格式不受支持）。卡片信息未写入；请重新选择卡面后重试。"
        else ->
            "保存${target}失败（$diagnostic）。卡片信息未写入；请记录括号内的错误类型后重试。"
    }
}

data class OpenPayUiState(
    val settings: AppSettings = AppSettings(),
    val cards: List<CardRecord> = emptyList(),
    val locked: Boolean = true,
    val lockBusy: Boolean = false,
    val lockNotice: String? = null,
    val totpBinding: TotpBindingInfo? = null,
    val totpSetup: TotpSetup? = null,
    val totpNotice: String? = null,
    val passkey: PasskeyCredentialSummary = PasskeyCredentialSummary(DEFAULT_USER_NAME, false, false),
    val passkeyNotice: String? = null,
    val biometricNotice: String? = null,
    val privacyNotice: String? = null,
    val customFaces: Map<String, ByteArray> = emptyMap(),
    val issuerArt: Map<String, ByteArray> = emptyMap(),
    val clipboardRemainingSeconds: Int? = null,
    val totpClipboardRemainingSeconds: Int? = null,
)

/**
 * Application-level state holder. CVV is intentionally absent from this ViewModel: the CVV
 * widget owns its own buffer inside :ui:designsystem and never emits it to any callback.
 */
class OpenPayViewModel(private val container: AppContainer) : ViewModel(), SecurityActions {
    val catalog get() = container.catalog
    val themeResolver get() = container.themeResolver

    private val mutableState = MutableStateFlow(OpenPayUiState())
    val uiState: StateFlow<OpenPayUiState> = mutableState.asStateFlow()

    private val totpVerifier = TotpVerifier(window = 1)
    private var pendingTotpConfig: TotpConfig? = null
    private var biometricProvider: BiometricAuthProvider? = null
    private var clipboardJob: Job? = null
    private var clipboardToken: String? = null
    private var clipboardOwner: ClipboardOwner? = null
    private val facesLoading = mutableSetOf<String>()
    private val artInFlight = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            val initial = runCatching { container.settingsRepository.current() }.getOrDefault(AppSettings())
            mutableState.update { it.copy(settings = initial, locked = initial.requiresUnlock) }
        }
        viewModelScope.launch {
            container.settingsRepository.settings.collect { settings ->
                mutableState.update { it.copy(settings = settings) }
                refreshIssuerArt()
            }
        }
        viewModelScope.launch {
            container.cardRepository.cards.collect { cards ->
                mutableState.update { it.copy(cards = cards) }
                loadFaces(cards)
                refreshIssuerArt()
            }
        }
        viewModelScope.launch {
            runCatching { container.cardRepository.refresh() }
        }
        viewModelScope.launch {
            runCatching { container.totpRepository.refresh() }
        }
        viewModelScope.launch {
            container.totpRepository.binding.collect { binding ->
                mutableState.update { it.copy(totpBinding = binding) }
                if (binding != null && !mutableState.value.settings.totpUnlockEnabled) {
                    runCatching { container.settingsRepository.update { it.copy(totpUnlockEnabled = true) } }
                }
            }
        }
        viewModelScope.launch {
            val settings = runCatching { container.settingsRepository.current() }.getOrDefault(AppSettings())
            val configured = runCatching { container.passkeyManager.isAvailable() }.getOrDefault(false)
            mutableState.update {
                it.copy(passkey = PasskeyCredentialSummary(DEFAULT_USER_NAME, configured, settings.passkeyUnlockEnabled))
            }
        }
    }

    fun attachBiometric(activity: FragmentActivity) {
        biometricProvider = BiometricAuthProvider(activity)
    }

    // ---------------------------------------------------------------------------------------
    // Cards
    // ---------------------------------------------------------------------------------------

    /**
     * [draft] and [newFaceBytes] contain no verification value by type. New face bytes stay in
     * memory until the card is saved; only then is an AES-GCM envelope written to private files.
     */
    suspend fun saveCard(draft: CardDraft, newFaceBytes: ByteArray?): CardSaveResult {
        val validation = CardValidator.validate(draft, container.catalog)
        if (!validation.isValid) return CardSaveResult.Invalid(validation.errors.values.toList())
        val month = draft.expiryMonth.toIntOrNull()
            ?: return CardSaveResult.Invalid(listOf("有效期月份无效，请重新输入。"))
        val year = ExpiryValidator.normalizeYear(draft.expiryYear)
            ?: return CardSaveResult.Invalid(listOf("有效期年份无效，请重新输入。"))
        var existing: CardRecord? = null
        val editingId = draft.id
        if (editingId != null) {
            existing = try {
                container.cardRepository.get(editingId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val diagnostic = errorClassChain(error)
                Log.w(SAVE_LOG_TAG, "读取待编辑卡片失败：$diagnostic")
                return CardSaveResult.Failed(
                    "无法读取要修改的原卡片（$diagnostic）。卡片信息未写入；请返回卡包后重试。",
                )
            }
            if (existing == null) {
                return CardSaveResult.Failed(
                    "找不到要修改的原卡片，可能已被删除或本机无法解密。卡片信息未写入；请返回卡包后重新打开编辑。",
                )
            }
        }
        val digits = CardNumberFormatter.digitsOnly(draft.pan)
        val local = CardIdentifier(container.catalog).identify(digits)
        val now = System.currentTimeMillis()
        var createdFaceId: String? = null
        var faceId: String? = draft.customFaceId
        var stage = CardSaveStage.CARD
        suspend fun cleanupCreatedFace() {
            createdFaceId?.let { created ->
                runCatching { container.cardRepository.deleteCustomFace(created) }
                mutableState.update { it.copy(customFaces = it.customFaces - created) }
            }
        }
        val saved = try {
            if (newFaceBytes != null) {
                stage = CardSaveStage.FACE
                val created = container.cardRepository.saveCustomFace(newFaceBytes)
                createdFaceId = created
                faceId = created
                mutableState.update { state ->
                    state.copy(customFaces = state.customFaces + (created to newFaceBytes.copyOf()))
                }
            }
            stage = CardSaveStage.CARD
            val record = CardRecord(
                id = existing?.id ?: UUID.randomUUID().toString(),
                pan = digits,
                expiryMonth = month,
                expiryYear = year,
                holderName = draft.holderName.trim(),
                label = draft.label.trim(),
                notes = draft.notes.trim(),
                kindId = draft.kindId ?: local.kindId,
                schemeId = draft.schemeId ?: local.schemeId,
                issuerId = draft.issuerId ?: local.issuerId,
                issuerName = draft.issuerName?.trim()?.takeIf { it.isNotBlank() }
                    ?: container.catalog.issuer(local.issuerId)?.displayName,
                customFaceId = faceId,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            )
            container.cardRepository.save(record)
        } catch (error: CancellationException) {
            // The face is not referenced by any card yet; remove it even while unwinding.
            withContext(NonCancellable) { cleanupCreatedFace() }
            throw error
        } catch (error: Exception) {
            cleanupCreatedFace()
            val diagnostic = errorClassChain(error)
            Log.w(SAVE_LOG_TAG, "卡片保存失败（阶段 $stage）：$diagnostic")
            return CardSaveResult.Failed(cardSaveFailure(stage, error))
        }
        // The card row is committed from here on. Failure to remove an old face must never
        // report the save as failed and must never delete the new face.
        existing?.customFaceId?.let { oldFaceId ->
            if (oldFaceId != faceId) {
                runCatching { container.cardRepository.deleteCustomFace(oldFaceId) }
                mutableState.update { it.copy(customFaces = it.customFaces - oldFaceId) }
            }
        }
        return CardSaveResult.Saved(saved.id)
    }

    suspend fun deleteCard(id: String): Boolean {
        val existing = runCatching { container.cardRepository.get(id) }.getOrNull() ?: return false
        return try {
            container.cardRepository.delete(id)
            mutableState.update { state ->
                state.copy(
                    cards = state.cards.filterNot { it.id == id },
                    customFaces = existing.customFaceId?.let { faceId -> state.customFaces - faceId }
                        ?: state.customFaces,
                )
            }
            true
        } catch (error: Exception) {
            false
        }
    }

    suspend fun recognizeCard(raw: String) = container.recognitionUseCase.recognize(raw)

    private fun loadFaces(cards: List<CardRecord>) {
        val needed = cards.mapNotNull { it.customFaceId }.toSet()
        val snapshot = mutableState.value
        if (snapshot.customFaces.keys.any { it !in needed }) {
            mutableState.update { state -> state.copy(customFaces = state.customFaces.filterKeys { it in needed }) }
        }
        needed.forEach { faceId ->
            if (mutableState.value.customFaces[faceId] == null && facesLoading.add(faceId)) {
                viewModelScope.launch {
                    val bytes = runCatching { container.cardRepository.loadCustomFace(faceId) }.getOrNull()
                    facesLoading.remove(faceId)
                    if (bytes != null && mutableState.value.cards.any { it.customFaceId == faceId }) {
                        mutableState.update { it.copy(customFaces = it.customFaces + (faceId to bytes)) }
                    }
                }
            }
        }
    }

    private fun refreshIssuerArt() {
        val snapshot = mutableState.value
        if (!snapshot.settings.issuerArtEnabled) {
            if (snapshot.issuerArt.isNotEmpty()) mutableState.update { it.copy(issuerArt = emptyMap()) }
            return
        }
        val allowNetwork = snapshot.settings.artNetworkAllowed
        val issuers = snapshot.cards.mapNotNull { it.issuerId?.takeIf { id -> id.isNotBlank() } }.distinct()
        val keep = issuers.toSet()
        if (snapshot.issuerArt.keys.any { it !in keep }) {
            mutableState.update { state -> state.copy(issuerArt = state.issuerArt.filterKeys { it in keep }) }
        }
        issuers.forEach { issuerId ->
            val key = "$issuerId:$allowNetwork"
            if (artInFlight.add(key)) {
                viewModelScope.launch {
                    val bytes = runCatching { container.issuerArtRepository.obtain(issuerId, allowNetwork) }.getOrNull()
                    artInFlight.remove(key)
                    if (bytes != null && mutableState.value.settings.issuerArtEnabled) {
                        mutableState.update { state ->
                            state.copy(issuerArt = state.issuerArt + (issuerId to bytes))
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // App lock and privacy
    // ---------------------------------------------------------------------------------------

    fun onAppBackgrounded() {
        clearClipboardNow()
        if (pendingTotpConfig != null) {
            clearPendingTotp("已进入后台，未完成的 TOTP 绑定已取消并清除临时密钥。")
        }
        if (mutableState.value.settings.requiresUnlock) {
            mutableState.update { it.copy(locked = true, lockBusy = false, lockNotice = null) }
        }
    }

    suspend fun unlockWithPasskey() {
        performUnlock(container.passkeyManager)
    }

    suspend fun unlockWithBiometric() {
        val provider = biometricProvider
        if (provider == null) {
            mutableState.update { it.copy(lockNotice = "系统生物识别尚未就绪，请重试。", lockBusy = false) }
            return
        }
        performUnlock(provider)
    }

    /** Prompts for a sensitive-action second factor without changing the unlock state. */
    suspend fun authenticateBiometric(): AuthResult {
        if (!mutableState.value.settings.biometricUnlockEnabled) return AuthResult.NotConfigured
        val provider = biometricProvider ?: return AuthResult.NotAvailable
        return try {
            provider.authenticate()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AuthResult.Failed("系统生物识别未完成")
        }
    }

    suspend fun unlockWithTotp(code: String) {
        if (mutableState.value.lockBusy) return
        mutableState.update { it.copy(lockBusy = true, lockNotice = null) }
        val ok = verifyActiveTotp(code)
        if (ok) {
            mutableState.update { it.copy(locked = false, lockBusy = false, lockNotice = null) }
        } else {
            mutableState.update {
                it.copy(lockBusy = false, lockNotice = "动态码不正确或已使用，请等待下一个 30 秒周期后重试。")
            }
        }
    }

    private suspend fun performUnlock(provider: AuthProvider) {
        if (mutableState.value.lockBusy) return
        mutableState.update { it.copy(lockBusy = true, lockNotice = null) }
        val result = try {
            provider.authenticate()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AuthResult.Failed("认证服务暂不可用")
        }
        when (result) {
            is AuthResult.Success -> mutableState.update {
                it.copy(locked = false, lockBusy = false, lockNotice = null)
            }
            AuthResult.Cancelled -> mutableState.update { it.copy(lockBusy = false, lockNotice = null) }
            AuthResult.NotAvailable -> mutableState.update {
                it.copy(lockBusy = false, lockNotice = "此设备暂不可用所选认证方式。")
            }
            AuthResult.NotConfigured -> mutableState.update {
                it.copy(lockBusy = false, lockNotice = "所选认证方式尚未配置。")
            }
            is AuthResult.Failed -> mutableState.update {
                it.copy(lockBusy = false, lockNotice = result.userMessage)
            }
        }
    }

    suspend fun verifyTotpForSensitiveAction(code: String): Boolean = verifyActiveTotp(code)

    private suspend fun verifyActiveTotp(code: String): Boolean {
        if (code.filterNot { it.isWhitespace() }.length !in 6..8) return false
        val config = runCatching { container.totpRepository.readConfig() }.getOrNull() ?: return false
        return try {
            totpVerifier.verify(config, code)
        } finally {
            config.secret.fill(0)
        }
    }

    fun copyPanAfterVerification(pan: String) {
        copySensitiveToClipboard(ClipboardOwner.PAN, "OpenPay 卡号", pan)
    }

    override fun copyTotpSetupKey(): Boolean {
        val setup = mutableState.value.totpSetup ?: return false
        if (pendingTotpConfig == null) return false
        return copySensitiveToClipboard(ClipboardOwner.TOTP_SETUP, "OpenPay 设置密钥", setup.manualKey)
    }

    private fun copySensitiveToClipboard(owner: ClipboardOwner, label: String, value: String): Boolean {
        // Only one tracked clipboard value exists at a time. Replacing it invalidates the old
        // countdown immediately; the token check guarantees we never clear someone else's clip.
        clearClipboardNow()
        val token = container.sensitiveClipboard.copy(label, value) ?: return false
        clipboardToken = token
        clipboardOwner = owner
        clipboardJob = viewModelScope.launch {
            var remaining = CLIPBOARD_SECONDS
            publishClipboardCountdown(owner, remaining)
            while (remaining > 0) {
                delay(1000)
                remaining -= 1
                if (remaining <= 0) {
                    container.sensitiveClipboard.clearIfOwned(token)
                    if (clipboardToken == token) {
                        clipboardToken = null
                        clipboardOwner = null
                    }
                    publishClipboardCountdown(owner, null)
                } else {
                    publishClipboardCountdown(owner, remaining)
                }
            }
        }
        return true
    }

    private fun publishClipboardCountdown(owner: ClipboardOwner, seconds: Int?) {
        mutableState.update {
            when (owner) {
                ClipboardOwner.PAN -> it.copy(clipboardRemainingSeconds = seconds)
                ClipboardOwner.TOTP_SETUP -> it.copy(totpClipboardRemainingSeconds = seconds)
            }
        }
    }

    fun clearClipboardNow() {
        clipboardJob?.cancel()
        clipboardJob = null
        clipboardToken?.let { token -> container.sensitiveClipboard.clearIfOwned(token) }
        clipboardToken = null
        clipboardOwner = null
        if (mutableState.value.clipboardRemainingSeconds != null ||
            mutableState.value.totpClipboardRemainingSeconds != null
        ) {
            mutableState.update {
                it.copy(clipboardRemainingSeconds = null, totpClipboardRemainingSeconds = null)
            }
        }
    }

    private fun clearClipboardIfOwner(owner: ClipboardOwner) {
        if (clipboardOwner == owner) {
            clearClipboardNow()
        }
    }

    private fun clearPendingTotp(notice: String? = null) {
        clearClipboardIfOwner(ClipboardOwner.TOTP_SETUP)
        pendingTotpConfig?.secret?.fill(0)
        pendingTotpConfig = null
        mutableState.update { state ->
            state.copy(totpSetup = null, totpNotice = notice ?: state.totpNotice)
        }
    }

    // ---------------------------------------------------------------------------------------
    // TOTP management (SecurityActions)
    // ---------------------------------------------------------------------------------------

    override fun generateTotpSetup(issuer: String, account: String) {
        val config = runCatching {
            TotpConfig(
                issuer = issuer.trim().ifBlank { "OpenPay Wallet" },
                account = account.trim().ifBlank { "本地钱包" },
                secret = Totp.randomSecret(),
            )
        }.getOrNull()
        if (config == null) {
            mutableState.update { it.copy(totpNotice = "无法生成 TOTP 密钥，请检查签发方与账号名称。") }
            return
        }
        clearPendingTotp()
        pendingTotpConfig = config
        mutableState.update {
            it.copy(
                totpSetup = TotpSetup(
                    issuer = config.issuer,
                    account = config.account,
                    uri = OtpAuthUri.build(config),
                    manualKey = config.base32Secret(),
                ),
                totpNotice = null,
            )
        }
    }

    override suspend fun importTotpUri(uri: String): Boolean {
        val parsed = runCatching { OtpAuthUri.parse(uri) }.getOrNull()
        if (parsed == null) {
            mutableState.update {
                it.copy(totpNotice = "无法解析该链接。请使用有效的 otpauth://totp/ 链接，且不支持 HOTP。")
            }
            return false
        }
        clearPendingTotp()
        pendingTotpConfig = parsed
        mutableState.update {
            it.copy(
                totpSetup = TotpSetup(
                    issuer = parsed.issuer,
                    account = parsed.account,
                    uri = OtpAuthUri.build(parsed),
                    manualKey = parsed.base32Secret(),
                ),
                totpNotice = null,
            )
        }
        return true
    }

    override suspend fun confirmTotpSetup(code: String): TotpConfirmResult {
        val pending = pendingTotpConfig
        if (pending == null) {
            mutableState.update { it.copy(totpNotice = "没有待确认的绑定。") }
            return TotpConfirmResult.NoPending
        }
        val valid = totpVerifier.verify(pending, code, enforceReplayProtection = false)
        if (!valid) {
            mutableState.update { it.copy(totpNotice = "动态码不正确，请核对 Google Authenticator 中的当前动态码。") }
            return TotpConfirmResult.InvalidCode
        }
        return try {
            container.totpRepository.save(pending)
            totpVerifier.resetReplayProtection()
            runCatching { container.settingsRepository.update { it.copy(totpUnlockEnabled = true) } }
            clearPendingTotp()
            mutableState.update {
                it.copy(
                    totpSetup = null,
                    totpNotice = "已绑定 Google Authenticator。查看和复制敏感信息时需要二次验证。",
                )
            }
            TotpConfirmResult.Confirmed
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val diagnostic = errorClassChain(error)
            Log.w(SAVE_LOG_TAG, "TOTP 绑定保存失败：$diagnostic")
            mutableState.update {
                it.copy(totpNotice = "已输入正确的动态码，但加密保存失败（$diagnostic）。新密钥未写入，可重试；若仍失败请复制本提示。")
            }
            TotpConfirmResult.Failed(diagnostic)
        }
    }

    override suspend fun rotateTotpWithCurrentCode(code: String): Boolean {
        val active = runCatching { container.totpRepository.readConfig() }.getOrNull() ?: return false
        val valid = try {
            totpVerifier.verify(active, code)
        } finally {
            active.secret.fill(0)
        }
        if (!valid) return false
        val replacement = runCatching {
            TotpConfig(
                issuer = active.issuer,
                account = active.account,
                secret = Totp.randomSecret(),
                digits = active.digits,
                periodSeconds = active.periodSeconds,
                algorithm = active.algorithm,
            )
        }.getOrNull()
        if (replacement == null) {
            mutableState.update { it.copy(totpNotice = "无法生成新密钥，请重试。") }
            return false
        }
        clearPendingTotp()
        pendingTotpConfig = replacement
        mutableState.update {
            it.copy(
                totpSetup = TotpSetup(
                    issuer = replacement.issuer,
                    account = replacement.account,
                    uri = OtpAuthUri.build(replacement),
                    manualKey = replacement.base32Secret(),
                ),
                totpNotice = null,
            )
        }
        return true
    }

    override suspend fun unbindTotpWithCurrentCode(code: String): Boolean {
        val active = runCatching { container.totpRepository.readConfig() }.getOrNull()
        if (active == null) {
            mutableState.update { it.copy(totpNotice = "本机没有已绑定的 TOTP。") }
            return false
        }
        val valid = try {
            totpVerifier.verify(active, code)
        } finally {
            active.secret.fill(0)
        }
        if (!valid) return false
        clearPendingTotp()
        return try {
            container.totpRepository.unbind()
            runCatching { container.settingsRepository.update { it.copy(totpUnlockEnabled = false) } }
            totpVerifier.resetReplayProtection()
            mutableState.update {
                it.copy(totpSetup = null, totpNotice = "已解绑 Google Authenticator，并删除本机密文与 Keystore 密钥。")
            }
            true
        } catch (error: Exception) {
            mutableState.update { it.copy(totpNotice = "解绑失败，请重试。") }
            false
        }
    }

    override fun cancelTotpSetup() {
        val hadPending = pendingTotpConfig != null || mutableState.value.totpSetup != null
        clearPendingTotp(if (hadPending) "已取消绑定，临时密钥已清除。" else null)
    }

    // ---------------------------------------------------------------------------------------
    // Passkey and biometric (SecurityActions)
    // ---------------------------------------------------------------------------------------

    override suspend fun registerPasskey(): PasskeyOutcome {
        val result = try {
            container.passkeyManager.register(DEFAULT_USER_NAME, "OpenPay 钱包")
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }
        return when (result) {
            is PasskeyRegistrationResult.Verified -> {
                runCatching { container.settingsRepository.update { it.copy(passkeyUnlockEnabled = true) } }
                val configured = runCatching { container.passkeyManager.isAvailable() }.getOrDefault(true)
                mutableState.update {
                    it.copy(
                        passkey = PasskeyCredentialSummary(DEFAULT_USER_NAME, configured, true),
                        passkeyNotice = "已创建通行密钥并启用登录。凭证由系统凭证提供器保管。",
                    )
                }
                PasskeyOutcome.VERIFIED
            }
            is PasskeyRegistrationResult.Rejected -> {
                mutableState.update { it.copy(passkeyNotice = result.reason) }
                PasskeyOutcome.REJECTED
            }
            PasskeyRegistrationResult.NotConfigured, null -> {
                mutableState.update {
                    it.copy(passkeyNotice = "尚未配置通行密钥验证后端，当前无法创建。")
                }
                PasskeyOutcome.NOT_CONFIGURED
            }
        }
    }

    override fun disablePasskey() {
        viewModelScope.launch {
            val result = runCatching { container.settingsRepository.update { it.copy(passkeyUnlockEnabled = false) } }
            if (result.isSuccess) {
                mutableState.update {
                    it.copy(
                        passkey = it.passkey.copy(registered = false),
                        passkeyNotice = "已停用本机通行密钥登录入口。系统凭证管理器中的凭证仍需在系统设置中删除。",
                    )
                }
            } else {
                mutableState.update { it.copy(passkeyNotice = "设置保存失败，请重试。") }
            }
        }
    }

    override suspend fun enableBiometric(): AuthResult {
        val provider = biometricProvider
        if (provider == null) {
            mutableState.update { it.copy(biometricNotice = "系统生物识别暂不可用，请稍后重试。") }
            return AuthResult.NotAvailable
        }
        val result = try {
            provider.authenticate()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AuthResult.Failed("系统生物识别未完成")
        }
        when (result) {
            is AuthResult.Success -> {
                val saved = runCatching { container.settingsRepository.update { it.copy(biometricUnlockEnabled = true) } }
                mutableState.update {
                    it.copy(
                        biometricNotice = if (saved.isSuccess) "已启用系统生物识别，用于解锁和敏感操作二次确认。"
                        else "验证已通过，但设置保存失败，请重试。",
                    )
                }
            }
            AuthResult.Cancelled -> mutableState.update { it.copy(biometricNotice = "验证已取消，生物识别未启用。") }
            AuthResult.NotAvailable -> mutableState.update {
                it.copy(biometricNotice = "此设备没有可用的 BIOMETRIC_STRONG 强生物识别，无法启用。")
            }
            AuthResult.NotConfigured -> mutableState.update { it.copy(biometricNotice = "尚未配置系统生物识别。") }
            is AuthResult.Failed -> mutableState.update { it.copy(biometricNotice = result.userMessage) }
        }
        return result
    }

    override fun disableBiometric() {
        viewModelScope.launch {
            val result = runCatching { container.settingsRepository.update { it.copy(biometricUnlockEnabled = false) } }
            mutableState.update {
                it.copy(biometricNotice = if (result.isSuccess) "已关闭系统生物识别。" else "设置保存失败，请重试。")
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Privacy switches (SecurityActions)
    // ---------------------------------------------------------------------------------------

    private fun launchSettingsUpdate(notice: String, transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            val result = runCatching { container.settingsRepository.update(transform) }
            mutableState.update {
                it.copy(privacyNotice = if (result.isSuccess) notice else "设置保存失败，请重试。")
            }
        }
    }

    override fun setSecureFlag(enabled: Boolean) {
        launchSettingsUpdate("已更新防截屏开关；敏感页面仍始终强制防护。") { it.copy(secureFlag = enabled) }
    }

    override fun setOfflineMode(enabled: Boolean) {
        launchSettingsUpdate(
            if (enabled) "已开启完全离线模式，BIN 查询与在线卡面已关闭。"
            else "已关闭完全离线模式；BIN 查询与在线发卡行卡面保持关闭，需按需手动开启。",
        ) { settings ->
            if (enabled) settings.copy(offlineMode = true, binLookupEnabled = false, issuerArtEnabled = false)
            else settings.copy(offlineMode = false)
        }
    }

    override fun setBinLookupEnabled(enabled: Boolean) {
        if (mutableState.value.settings.offlineMode) {
            mutableState.update { it.copy(privacyNotice = "完全离线模式下不可开启 BIN 查询。") }
            return
        }
        launchSettingsUpdate(
            if (enabled) "BIN 查询已开启：仅发送卡号前 6~8 位，失败自动回退本地规则。"
            else "BIN 查询已关闭，仅使用本地规则。",
        ) { settings -> settings.copy(binLookupEnabled = enabled) }
    }

    override fun setIssuerArtEnabled(enabled: Boolean) {
        if (mutableState.value.settings.offlineMode) {
            mutableState.update { it.copy(privacyNotice = "完全离线模式下不可开启在线发卡行卡面。") }
            return
        }
        launchSettingsUpdate(
            if (enabled) "在线发卡行卡面已开启：仅发送发卡行 ID 获取公开图片，失败回退本地 JSON 主题。"
            else "在线发卡行卡面已关闭，使用本地 JSON 主题。",
        ) { settings -> settings.copy(issuerArtEnabled = enabled) }
    }

    override fun clearArtCache() {
        viewModelScope.launch {
            val result = runCatching { container.issuerArtRepository.clearCache() }
            mutableState.update {
                it.copy(
                    issuerArt = emptyMap(),
                    privacyNotice = if (result.isSuccess) "已清除缓存的公开卡面。" else "清除缓存失败，请重试。",
                )
            }
        }
    }

    override fun onCleared() {
        clearClipboardNow()
        pendingTotpConfig?.secret?.fill(0)
        pendingTotpConfig = null
        super.onCleared()
    }

    companion object {
        private const val CLIPBOARD_SECONDS = 30

        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return OpenPayViewModel(container) as T
                }
            }
    }
}
