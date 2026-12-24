package app.openpay.wallet.feature.wallet

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openpay.wallet.designsystem.card.CardFace
import app.openpay.wallet.designsystem.glass.GlassHairline
import app.openpay.wallet.designsystem.glass.GlassSurface
import app.openpay.wallet.designsystem.glass.OpenPayIconButton
import app.openpay.wallet.designsystem.glass.OpenPayPrimaryButton
import app.openpay.wallet.designsystem.glass.OpenPayTag
import app.openpay.wallet.designsystem.theme.OpenPayPalette
import app.openpay.wallet.domain.CardNumberFormatter
import app.openpay.wallet.domain.CardThemeResolver
import app.openpay.wallet.model.CardCatalog
import app.openpay.wallet.model.CardRecord

@Composable
fun WalletScreen(
    cards: List<CardRecord>,
    catalog: CardCatalog,
    resolver: CardThemeResolver,
    offlineMode: Boolean,
    customFaces: Map<String, ByteArray>,
    issuerArt: Map<String, ByteArray>,
    onAddCard: () -> Unit,
    onOpenCard: (String) -> Unit,
    onOpenSecurity: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var searchVisible by remember { mutableStateOf(false) }
    var selectedKindId by remember { mutableStateOf<String?>(null) }
    val kinds = remember(catalog) { catalog.kinds.sortedBy { it.order } }

    val filteredCards = remember(cards, query, selectedKindId, catalog) {
        val needle = query.trim().lowercase()
        cards.filter { card ->
            val matchesKind = selectedKindId == null || card.kindId == selectedKindId
            val haystack = listOfNotNull(
                card.label,
                card.holderName,
                card.issuerName,
                catalog.issuer(card.issuerId)?.displayName,
                catalog.scheme(card.schemeId)?.displayName,
                CardNumberFormatter.lastFour(card.pan),
            ).joinToString(" ").lowercase()
            matchesKind && (needle.isEmpty() || haystack.contains(needle))
        }
    }
    val filterSignature = "${selectedKindId.orEmpty()}|${query.trim()}"
    val pagerState = rememberPagerState(pageCount = { filteredCards.size })
    androidx.compose.runtime.LaunchedEffect(filterSignature, filteredCards.size) {
        if (filteredCards.isEmpty()) {
            if (pagerState.currentPage != 0) pagerState.scrollToPage(0)
        } else if (pagerState.currentPage >= filteredCards.size) {
            pagerState.scrollToPage(filteredCards.lastIndex)
        } else if (filterSignature.isNotEmpty()) {
            pagerState.scrollToPage(0)
        }
    }
    val focusedCard = filteredCards.getOrNull(pagerState.currentPage)

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 104.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "我的卡包",
                            style = MaterialTheme.typography.displaySmall,
                            color = OpenPayPalette.Ink,
                        )
                        Text(
                            text = "安静收好每一张卡，信息只留在这台设备。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OpenPayPalette.InkSoft,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OpenPayIconButton(
                            icon = Icons.Outlined.Search,
                            contentDescription = if (searchVisible) "收起搜索" else "搜索卡片",
                            onClick = {
                                searchVisible = !searchVisible
                                if (!searchVisible) query = ""
                            },
                        )
                        OpenPayIconButton(
                            icon = Icons.Outlined.Shield,
                            contentDescription = "安全与认证",
                            onClick = onOpenSecurity,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OpenPayTag(
                        text = if (offlineMode) "完全离线" else "按需联网",
                        color = if (offlineMode) OpenPayPalette.Positive else OpenPayPalette.AccentBlue,
                    )
                    OpenPayTag(text = "Keystore 本地加密", color = OpenPayPalette.AccentBlue)
                }

                if (searchVisible) {
                    WalletSearchField(
                        value = query,
                        onValueChange = { query = it.take(40) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterPill(
                        label = "全部",
                        selected = selectedKindId == null,
                        onClick = { selectedKindId = null },
                    )
                    kinds.forEach { kind ->
                        FilterPill(
                            label = kind.displayName,
                            selected = selectedKindId == kind.id,
                            onClick = { selectedKindId = kind.id },
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            when {
                cards.isEmpty() -> EmptyWalletPanel(
                    title = "还没有卡片",
                    body = "添加一张信用卡、借记卡或虚拟卡。卡号与备注会在写入前用设备密钥加密，CVV 从不保存。",
                    actionLabel = "添加第一张卡",
                    onAction = onAddCard,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                filteredCards.isEmpty() -> EmptyWalletPanel(
                    title = "没有匹配的卡片",
                    body = "换一个关键词或卡种筛选试试。",
                    actionLabel = "清除筛选",
                    onAction = {
                        query = ""
                        selectedKindId = null
                    },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                else -> {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        pageSpacing = 12.dp,
                        beyondViewportPageCount = 1,
                    ) { page ->
                        val record = filteredCards[page]
                        val focused = pagerState.currentPage == page
                        CardFace(
                            data = app.openpay.wallet.designsystem.card.CardFaceData(
                                schemeId = record.schemeId,
                                kindId = record.kindId,
                                issuerId = record.issuerId,
                                issuerName = record.issuerName,
                                pan = record.pan,
                                expiryMonth = record.expiryMonth,
                                expiryYear = record.expiryYear,
                                holderName = record.holderName,
                                label = record.label,
                                customFaceId = record.customFaceId,
                            ),
                            catalog = catalog,
                            resolver = resolver,
                            modifier = Modifier.clickable(enabled = focused) { onOpenCard(record.id) },
                            customFaceBytes = record.customFaceId?.let(customFaces::get),
                            issuerArtBytes = record.issuerId?.let(issuerArt::get),
                            revealSensitive = false,
                        )
                    }
                    if (filteredCards.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            repeat(filteredCards.size) { index ->
                                val selected = pagerState.currentPage == index
                                val dotWidth by animateDpAsState(
                                    targetValue = if (selected) 22.dp else 7.dp,
                                    animationSpec = tween(durationMillis = 180),
                                    label = "pager-dot",
                                )
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 3.dp)
                                        .height(7.dp)
                                        .width(dotWidth)
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) OpenPayPalette.Ink else OpenPayPalette.Ink.copy(alpha = 0.22f),
                                        ),
                                )
                            }
                        }
                    }
                    if (focusedCard != null) {
                        FocusedCardPanel(
                            card = focusedCard,
                            catalog = catalog,
                            position = pagerState.currentPage + 1,
                            total = filteredCards.size,
                            onOpen = { onOpenCard(focusedCard.id) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                        )
                    }
                }
            }
        }

        // Floating add button; it sits above the bottom navigation bar provided by the app shell.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 22.dp, bottom = 12.dp)
                .size(57.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = CircleShape,
                    ambientColor = Color(0x44204C7A),
                    spotColor = Color(0x33204C7A),
                )
                .clip(CircleShape)
                .background(OpenPayPalette.Ink)
                .semantics { contentDescription = "添加卡片" }
                .clickable(onClick = onAddCard),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(27.dp),
            )
        }
    }
}

@Composable
private fun WalletSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = true,
        textStyle = TextStyle(color = OpenPayPalette.Ink, fontSize = 15.sp, lineHeight = 21.sp),
        cursorBrush = SolidColor(OpenPayPalette.AccentBlue),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .clip(shape)
                    .background(Color.White.copy(alpha = 0.55f))
                    .border(1.dp, GlassHairline, shape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = OpenPayPalette.Muted,
                    modifier = Modifier.size(18.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = "搜索标签、发卡行、持卡人或卡号末四位",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OpenPayPalette.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
                if (value.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "清除搜索",
                        tint = OpenPayPalette.Muted,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { onValueChange("") },
                    )
                }
            }
        },
    )
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) OpenPayPalette.Ink else Color.White.copy(alpha = 0.52f))
            .then(if (selected) Modifier else Modifier.border(1.dp, GlassHairline, shape))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Color.White else OpenPayPalette.InkSoft,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmptyWalletPanel(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        contentPadding = PaddingValues(24.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.CreditCard,
            contentDescription = null,
            tint = OpenPayPalette.AccentBlue,
            modifier = Modifier.size(36.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(text = title, style = MaterialTheme.typography.titleLarge, color = OpenPayPalette.Ink)
        Spacer(Modifier.height(8.dp))
        Text(text = body, style = MaterialTheme.typography.bodyMedium, color = OpenPayPalette.InkSoft)
        Spacer(Modifier.height(20.dp))
        OpenPayPrimaryButton(
            text = actionLabel,
            onClick = onAction,
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.Add,
        )
    }
}

@Composable
private fun FocusedCardPanel(
    card: CardRecord,
    catalog: CardCatalog,
    position: Int,
    total: Int,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val issuerName = card.issuerName?.takeIf { it.isNotBlank() }
        ?: catalog.issuer(card.issuerId)?.displayName
        ?: "未识别发卡行"
    val schemeName = catalog.scheme(card.schemeId)?.displayName ?: "其他卡组织"
    val kindName = catalog.kind(card.kindId)?.displayName ?: "银行卡"
    GlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(26.dp),
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = card.label.ifBlank { issuerName },
                    style = MaterialTheme.typography.titleLarge,
                    color = OpenPayPalette.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$issuerName · $schemeName · $kindName",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpenPayPalette.InkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "卡号末四位 ${CardNumberFormatter.lastFour(card.pan)}  ·  第 $position / $total 张",
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenPayPalette.Muted,
                )
            }
            Spacer(Modifier.width(10.dp))
            Icon(
                imageVector = Icons.Outlined.QrCodeScanner,
                contentDescription = "查看卡片详情",
                tint = OpenPayPalette.AccentBlue,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.44f))
                    .border(1.dp, GlassHairline, CircleShape)
                    .clickable(onClick = onOpen)
                    .padding(9.dp),
            )
        }
        if (card.notes.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = card.notes,
                style = MaterialTheme.typography.bodySmall,
                color = OpenPayPalette.Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
