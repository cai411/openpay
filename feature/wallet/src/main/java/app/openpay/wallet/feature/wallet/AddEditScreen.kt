package app.openpay.wallet.feature.wallet

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openpay.wallet.designsystem.card.CardFace
import app.openpay.wallet.designsystem.card.toFaceData
import app.openpay.wallet.designsystem.glass.CopyableMessageText
import app.openpay.wallet.designsystem.glass.GlassHairline
import app.openpay.wallet.designsystem.glass.GlassSurface
import app.openpay.wallet.designsystem.glass.OpenPayIconButton
import app.openpay.wallet.designsystem.glass.OpenPayPrimaryButton
import app.openpay.wallet.designsystem.secure.MaskedCvvField
import app.openpay.wallet.designsystem.theme.OpenPayPalette
import app.openpay.wallet.domain.CardField
import app.openpay.wallet.domain.CardIdentifier
import app.openpay.wallet.domain.CardNumberFormatter
import app.openpay.wallet.domain.CardThemeResolver
import app.openpay.wallet.domain.CardValidationResult
import app.openpay.wallet.domain.CardValidator
import app.openpay.wallet.domain.usecase.CardRecognition
import app.openpay.wallet.domain.usecase.RecognitionSource
import app.openpay.wallet.model.CardCatalog
import app.openpay.wallet.model.CardDraft
import app.openpay.wallet.model.CardRecord
import app.openpay.wallet.model.CardSaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun CardRecord.toDraft(): CardDraft = CardDraft(
    id = id,
    pan = pan,
    expiryMonth = "%02d".format(expiryMonth),
    expiryYear = "%02d".format(expiryYear % 100),
    holderName = holderName,
    label = label,
    notes = notes,
    kindId = kindId,
    schemeId = schemeId,
    issuerId = issuerId,
    issuerName = issuerName,
    customFaceId = customFaceId,
)

@Composable
fun AddEditScreen(
    initial: CardRecord?,
    catalog: CardCatalog,
    resolver: CardThemeResolver,
    initialCustomFaceBytes: ByteArray?,
    issuerArt: Map<String, ByteArray>,
    onRecognize: suspend (String) -> CardRecognition,
    onSave: suspend (CardDraft, ByteArray?) -> CardSaveResult,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEditing = initial != null
    var draft by remember(initial?.id) { mutableStateOf(initial?.toDraft() ?: CardDraft()) }
    var pendingFaceBytes by remember(initial?.id) { mutableStateOf<ByteArray?>(null) }
    var faceProcessing by remember { mutableStateOf(false) }
    var faceError by remember { mutableStateOf<String?>(null) }
    var attemptedSave by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var recognitionSource by remember { mutableStateOf<RecognitionSource?>(null) }
    var recognizing by remember { mutableStateOf(false) }

    val identification = remember(draft.pan, catalog) { CardIdentifier(catalog).identify(draft.pan) }
    val validation: CardValidationResult = remember(draft, catalog) { CardValidator.validate(draft, catalog) }
    val digits = CardNumberFormatter.digitsOnly(draft.pan)
    // Keep the CVV length aligned with the scheme that will actually be saved. A board-level
    // rule override applies only when the selected scheme still matches local identification.
    val cvvSchemeId = draft.schemeId ?: identification.schemeId
    val cvvScheme = catalog.scheme(cvvSchemeId)
    val cvvDigits = if (draft.schemeId == null || cvvSchemeId == identification.schemeId) {
        identification.cvvLength ?: cvvScheme?.cvvLength ?: 3
    } else {
        cvvScheme?.cvvLength ?: 3
    }

    val pickFaceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                faceProcessing = true
                faceError = null
                val processed = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            CardImageCropper.cropCenter(stream)
                        }
                    }.getOrNull()
                }
                if (processed != null) {
                    pendingFaceBytes = processed
                    faceError = null
                } else {
                    faceError = "无法读取这张图片，请换一张或重试"
                }
                faceProcessing = false
            }
        }
    }

    fun onPanChanged(input: String) {
        val nextDigits = CardNumberFormatter.digitsOnly(input).take(19)
        val next = draft.copy(pan = nextDigits)
        val local = CardIdentifier(catalog).identify(nextDigits)
        draft = next.copy(
            schemeId = local.schemeId,
            kindId = local.kindId,
            issuerId = local.issuerId,
            issuerName = catalog.issuer(local.issuerId)?.displayName,
        )
    }

    LaunchedEffect(draft.pan) {
        val current = CardNumberFormatter.digitsOnly(draft.pan)
        if (current.length < 6) {
            recognitionSource = null
            recognizing = false
            return@LaunchedEffect
        }
        delay(350)
        recognizing = true
        val result = runCatching { onRecognize(draft.pan) }.getOrNull()
        if (result != null) {
            draft = draft.copy(
                schemeId = result.schemeId,
                kindId = result.kindId,
                issuerId = result.issuerId,
                issuerName = result.issuerName,
            )
            recognitionSource = result.source
        } else {
            recognitionSource = RecognitionSource.LOCAL_FALLBACK
        }
        recognizing = false
    }

    val previewCustomBytes = pendingFaceBytes
        ?: if (draft.customFaceId != null && draft.customFaceId == initial?.customFaceId) initialCustomFaceBytes else null
    val previewDraft = draft.copy(customFaceId = draft.customFaceId ?: if (pendingFaceBytes != null) "pending" else null)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 36.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OpenPayIconButton(
                icon = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
            )
            Column {
                Text(
                    text = if (isEditing) "编辑卡片" else "添加卡片",
                    style = MaterialTheme.typography.headlineMedium,
                    color = OpenPayPalette.Ink,
                )
                Text(
                    text = "敏感信息在写入前由设备密钥加密",
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenPayPalette.InkSoft,
                )
            }
        }

        CardFace(
            data = previewDraft.toFaceData(),
            catalog = catalog,
            resolver = resolver,
            modifier = Modifier.padding(horizontal = 22.dp),
            customFaceBytes = previewCustomBytes,
            issuerArtBytes = draft.issuerId?.let(issuerArt::get),
            revealSensitive = false,
        )

        Spacer(Modifier.height(14.dp))
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(24.dp),
            contentPadding = PaddingValues(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("卡面", style = MaterialTheme.typography.titleMedium, color = OpenPayPalette.Ink)
                    Text(
                        "自定义图片 → 发卡行专属 → 卡组织默认",
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenPayPalette.Muted,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            OpenPayPrimaryButton(
                text = if (faceProcessing) "正在处理图片…" else "选择本地图片",
                onClick = { pickFaceLauncher.launch("image/*") },
                modifier = Modifier.fillMaxWidth(),
                enabled = !faceProcessing,
                icon = Icons.Outlined.PhotoLibrary,
                filled = false,
            )
            val hasPreviewCustomFace = previewCustomBytes != null || previewDraft.customFaceId != null
            if (hasPreviewCustomFace) {
                Spacer(Modifier.height(8.dp))
                OpenPayPrimaryButton(
                    text = "移除自定义卡面",
                    onClick = {
                        pendingFaceBytes = null
                        draft = draft.copy(customFaceId = null)
                        faceError = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !faceProcessing,
                    filled = false,
                )
            }
            if (faceError != null) {
                Spacer(Modifier.height(8.dp))
                Text(faceError!!, style = MaterialTheme.typography.bodySmall, color = OpenPayPalette.Danger)
            }
        }

        Spacer(Modifier.height(16.dp))
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(28.dp),
            contentPadding = PaddingValues(18.dp),
        ) {
            Text("卡片信息", style = MaterialTheme.typography.titleLarge, color = OpenPayPalette.Ink)
            Spacer(Modifier.height(14.dp))
            OpenPayField(
                value = draft.pan,
                onValueChange = ::onPanChanged,
                label = "卡号",
                placeholder = "0000 0000 0000 0000",
                modifier = Modifier.fillMaxWidth(),
                error = if (attemptedSave) validation.error(CardField.PAN) else null,
                helper = recognitionStatusText(digits, identification.schemeId, catalog, recognitionSource, recognizing, identification.sampleRule),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Next,
                    autoCorrectEnabled = false,
                ),
                visualTransformation = PanGroupingTransformation(),
            )
            if (identification.sampleRule) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "识别到示例发卡行规则：Gate 虚拟卡的 BIN 范围是虚构示例，仅用于展示卡面解析。",
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenPayPalette.Warning,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OpenPayField(
                    value = draft.expiryMonth,
                    onValueChange = { raw ->
                        draft = draft.copy(expiryMonth = raw.filter { it in '0'..'9' }.take(2))
                    },
                    label = "有效期 · 月",
                    placeholder = "MM",
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false,
                    ),
                )
                OpenPayField(
                    value = draft.expiryYear,
                    onValueChange = { raw ->
                        draft = draft.copy(expiryYear = raw.filter { it in '0'..'9' }.take(2))
                    },
                    label = "有效期 · 年",
                    placeholder = "YY",
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false,
                    ),
                )
            }
            if (attemptedSave) {
                validation.error(CardField.EXPIRY)?.let { message ->
                    Spacer(Modifier.height(6.dp))
                    Text(message, style = MaterialTheme.typography.bodySmall, color = OpenPayPalette.Danger)
                }
            }
            Spacer(Modifier.height(12.dp))
            OpenPayField(
                value = draft.holderName,
                onValueChange = { draft = draft.copy(holderName = it.take(CardValidator.MAX_HOLDER_LENGTH)) },
                label = "持卡人姓名（选填）",
                placeholder = "与卡面一致",
                modifier = Modifier.fillMaxWidth(),
                error = if (attemptedSave) validation.error(CardField.HOLDER) else null,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    imeAction = ImeAction.Next,
                    autoCorrectEnabled = false,
                ),
            )
            Spacer(Modifier.height(12.dp))
            OpenPayField(
                value = draft.label,
                onValueChange = { draft = draft.copy(label = it.take(CardValidator.MAX_LABEL_LENGTH)) },
                label = "卡片标签（选填）",
                placeholder = "例如：日常消费、差旅、订阅",
                modifier = Modifier.fillMaxWidth(),
                error = if (attemptedSave) validation.error(CardField.LABEL) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            )
            Spacer(Modifier.height(12.dp))
            OpenPayField(
                value = draft.notes,
                onValueChange = { draft = draft.copy(notes = it.take(CardValidator.MAX_NOTES_LENGTH)) },
                label = "备注（选填）",
                placeholder = "仅保存在本机加密记录中",
                modifier = Modifier.fillMaxWidth(),
                error = if (attemptedSave) validation.error(CardField.NOTES) else null,
                singleLine = false,
                maxLines = 4,
                minHeight = 78.dp,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
            )

            Spacer(Modifier.height(16.dp))
            Text("卡组织", style = MaterialTheme.typography.labelLarge, color = OpenPayPalette.InkSoft)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(
                options = catalog.schemes.map { it.id to it.displayName },
                selectedId = draft.schemeId,
                onSelect = { id -> draft = draft.copy(schemeId = id) },
            )
            Spacer(Modifier.height(12.dp))
            Text("卡种", style = MaterialTheme.typography.labelLarge, color = OpenPayPalette.InkSoft)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(
                options = catalog.kinds.sortedBy { it.order }.map { it.id to it.displayName },
                selectedId = draft.kindId,
                onSelect = { id -> draft = draft.copy(kindId = id) },
            )
            Spacer(Modifier.height(12.dp))
            val issuerDisplay = draft.issuerName?.takeIf { it.isNotBlank() }
                ?: catalog.issuer(draft.issuerId)?.displayName
            Text(
                text = "发卡行：${issuerDisplay ?: "未识别（使用卡组织默认卡面）"}",
                style = MaterialTheme.typography.bodySmall,
                color = OpenPayPalette.Muted,
            )
        }

        Spacer(Modifier.height(16.dp))
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Text("CVV / CVC / CID 临时输入", style = MaterialTheme.typography.titleLarge, color = OpenPayPalette.Ink)
            Spacer(Modifier.height(4.dp))
            Text(
                "${cvvScheme?.displayName ?: "当前卡种"}：需输入 $cvvDigits 位安全码（位数为卡组织配置项）。只用于你本人核对卡面，可选且不会保存。",
                style = MaterialTheme.typography.bodySmall,
                color = OpenPayPalette.InkSoft,
            )
            Spacer(Modifier.height(10.dp))
            MaskedCvvField(digitCount = cvvDigits, modifier = Modifier.fillMaxWidth())
        }

        if (attemptedSave && !validation.isValid) {
            Spacer(Modifier.height(14.dp))
            CopyableMessageText(
                text = "请先修正以下问题：\n" + validation.errors.values.joinToString("\n"),
                style = MaterialTheme.typography.bodyMedium,
                color = OpenPayPalette.Danger,
                modifier = Modifier.padding(horizontal = 22.dp),
            )
        }
        if (saveError != null) {
            Spacer(Modifier.height(10.dp))
            CopyableMessageText(
                text = saveError!!,
                style = MaterialTheme.typography.bodyMedium,
                color = OpenPayPalette.Danger,
                modifier = Modifier.padding(horizontal = 22.dp),
            )
        }

        Spacer(Modifier.height(20.dp))
        OpenPayPrimaryButton(
            text = when {
                saving -> "正在加密保存…"
                isEditing -> "保存修改"
                else -> "保存卡片"
            },
            onClick = {
                attemptedSave = true
                saveError = null
                val currentValidation = CardValidator.validate(draft, catalog)
                if (!currentValidation.isValid) return@OpenPayPrimaryButton
                saving = true
                scope.launch {
                    val prepared = draft.copy(
                        kindId = draft.kindId ?: identification.kindId,
                        schemeId = draft.schemeId ?: identification.schemeId,
                        issuerId = draft.issuerId ?: identification.issuerId,
                        issuerName = draft.issuerName ?: catalog.issuer(identification.issuerId)?.displayName,
                    )
                    val result = try {
                        onSave(prepared, pendingFaceBytes)
                    } catch (error: CancellationException) {
                        saving = false
                        throw error
                    } catch (error: SecurityException) {
                        CardSaveResult.Failed("保存失败（${error.javaClass.simpleName}）。系统拒绝了本地存储或密钥访问，卡片信息未写入。")
                    } catch (error: Exception) {
                        CardSaveResult.Failed("保存失败（${error.javaClass.simpleName}）。卡片信息未写入，请重试。")
                    }
                    saving = false
                    when (result) {
                        is CardSaveResult.Saved -> {
                            pendingFaceBytes?.fill(0)
                            pendingFaceBytes = null
                            onSaved(result.id)
                        }
                        is CardSaveResult.Invalid -> {
                            attemptedSave = true
                            saveError = "保存被表单校验拦截：\n" + result.messages.joinToString("\n")
                        }
                        is CardSaveResult.Failed -> {
                            saveError = result.message
                        }
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            enabled = !saving && !faceProcessing,
            icon = Icons.Outlined.CheckCircle,
        )
        Spacer(Modifier.height(8.dp))
        OpenPayPrimaryButton(
            text = "取消并返回",
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            enabled = !saving,
            filled = false,
        )
    }
}

@Composable
private fun recognitionStatusText(
    digits: String,
    schemeId: String?,
    catalog: CardCatalog,
    source: RecognitionSource?,
    recognizing: Boolean,
    sampleRule: Boolean,
): String {
    if (digits.isEmpty()) return "仅在本机校验，未识别前不会发送任何数据"
    return when (source) {
        RecognitionSource.BIN_SERVICE -> "BIN 服务已补全卡组织 / 发卡行"
        RecognitionSource.LOCAL_FALLBACK -> "网络不可用，已回退本地规则"
        RecognitionSource.LOCAL_ONLY -> if (digits.length >= 6) "本地规则识别（未联网）" else "本地规则识别中…"
        null -> when {
            recognizing -> "正在识别…"
            digits.length >= 6 && schemeId != null -> "本地规则识别中…"
            schemeId != null -> "本地规则：${catalog.scheme(schemeId)?.displayName ?: schemeId}"
            else -> "暂未匹配本地卡组织规则"
        }
    }
}

@Composable
private fun ChoiceRow(
    options: List<Pair<String, String>>,
    selectedId: String?,
    onSelect: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (id, label) ->
            val selected = id == selectedId
            val shape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(if (selected) OpenPayPalette.Ink else Color.White.copy(alpha = 0.45f))
                    .then(if (selected) Modifier else Modifier.border(1.dp, GlassHairline, shape))
                    .clickable { onSelect(id) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) Color.White else OpenPayPalette.InkSoft,
                )
            }
        }
    }
}

@Composable
private fun OpenPayField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    helper: String? = null,
    singleLine: Boolean = true,
    maxLines: Int = 1,
    minHeight: Dp = 0.dp,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = OpenPayPalette.InkSoft)
        Spacer(Modifier.height(5.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = singleLine,
            maxLines = maxLines,
            textStyle = TextStyle(
                color = OpenPayPalette.Ink,
                fontSize = 16.sp,
                lineHeight = 23.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
            ),
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
            cursorBrush = SolidColor(OpenPayPalette.AccentBlue),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (minHeight > 0.dp) minHeight else 48.dp)
                        .clip(shape)
                        .background(Color.White.copy(alpha = 0.46f))
                        .border(
                            width = 1.dp,
                            brush = if (error != null) SolidColor(OpenPayPalette.Danger.copy(alpha = 0.55f)) else GlassHairline,
                            shape = shape,
                        )
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = OpenPayPalette.Muted,
                        )
                    }
                    innerTextField()
                }
            },
        )
        if (error != null) {
            Spacer(Modifier.height(5.dp))
            Text(error, style = MaterialTheme.typography.bodySmall, color = OpenPayPalette.Danger)
        } else if (!helper.isNullOrBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(helper, style = MaterialTheme.typography.bodySmall, color = OpenPayPalette.Muted)
        }
    }
}

/**
 * Displays raw card digits grouped as 4-4-4-4(-4) while the underlying state stays digits-only.
 * This is only a visual transformation; nothing here persists or logs the card number.
 */
private class PanGroupingTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text.filter { it in '0'..'9' }
        val grouped = CardNumberFormatter.groupDigits(digits)
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val original = offset.coerceIn(0, digits.length)
                return (original + original / 4).coerceAtMost(grouped.length)
            }

            override fun transformedToOriginal(offset: Int): Int {
                val transformed = offset.coerceIn(0, grouped.length)
                return (transformed - transformed / 5).coerceIn(0, digits.length)
            }
        }
        return TransformedText(AnnotatedString(grouped), mapping)
    }
}
