package app.openpay.wallet.feature.wallet

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.openpay.wallet.designsystem.card.CardFace
import app.openpay.wallet.designsystem.card.toFaceData
import app.openpay.wallet.designsystem.glass.GlassIconButton
import app.openpay.wallet.designsystem.glass.GlassNavigationBar
import app.openpay.wallet.designsystem.glass.GlassPrimaryAction
import app.openpay.wallet.designsystem.glass.GlassScreen
import app.openpay.wallet.designsystem.glass.GlassTab
import app.openpay.wallet.designsystem.glass.GlassTopBar
import app.openpay.wallet.designsystem.glass.glassBottomInset
import app.openpay.wallet.designsystem.glass.glassContentTopPadding
import app.openpay.wallet.domain.CardNumberFormatter
import app.openpay.wallet.domain.CardThemeResolver
import app.openpay.wallet.model.CardCatalog
import app.openpay.wallet.model.CardRecord
import kotlin.math.abs

private enum class WalletContentMode { EMPTY, NO_MATCHES, CARDS }

private data class FocusedCardUi(
    val card: CardRecord,
    val position: Int,
    val total: Int,
)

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
    val scheme = MaterialTheme.colorScheme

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
    val hasActiveFilter = selectedKindId != null || query.isNotBlank()
    val filterSignature = "${selectedKindId.orEmpty()}|${query.trim().lowercase()}"
    val pagerState = rememberPagerState(pageCount = { filteredCards.size })
    LaunchedEffect(filterSignature, filteredCards.size, cards.size) {
        when {
            filteredCards.isEmpty() -> if (pagerState.currentPage != 0) pagerState.scrollToPage(0)
            hasActiveFilter -> pagerState.scrollToPage(0)
            pagerState.currentPage > filteredCards.lastIndex -> pagerState.scrollToPage(filteredCards.lastIndex)
        }
    }
    LaunchedEffect(cards.isEmpty()) {
        if (cards.isEmpty()) {
            searchVisible = false
            query = ""
            selectedKindId = null
        }
    }

    val focusedUi = filteredCards.getOrNull(pagerState.currentPage)?.let {
        FocusedCardUi(card = it, position = pagerState.currentPage + 1, total = filteredCards.size)
    }
    val mode = when {
        cards.isEmpty() -> WalletContentMode.EMPTY
        filteredCards.isEmpty() -> WalletContentMode.NO_MATCHES
        else -> WalletContentMode.CARDS
    }
    val topClearance = glassContentTopPadding()
    val bottomClearance = glassBottomInset() + 112.dp
    val clearFilters = {
        query = ""
        selectedKindId = null
    }

    GlassScreen(
        modifier = modifier,
        topBar = {
            GlassTopBar(
                actions = {
                    if (cards.isNotEmpty()) {
                        GlassIconButton(
                            icon = if (searchVisible) Icons.Outlined.Close else Icons.Outlined.Search,
                            contentDescription = if (searchVisible) "关闭搜索" else "搜索卡片",
                            onClick = {
                                if (searchVisible) {
                                    searchVisible = false
                                    query = ""
                                } else {
                                    searchVisible = true
                                }
                            },
                        )
                    }
                    GlassIconButton(
                        icon = Icons.Outlined.Shield,
                        contentDescription = "安全与认证",
                        onClick = onOpenSecurity,
                    )
                },
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = filteredCards.isNotEmpty(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 94.dp),
                enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.88f, animationSpec = tween(280)),
                exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.92f, animationSpec = tween(180)),
            ) {
                GlassPrimaryAction(
                    text = "添加卡片",
                    onClick = onAddCard,
                    icon = Icons.Outlined.Add,
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                GlassNavigationBar(
                    selected = GlassTab.WALLET,
                    onWallet = {},
                    onSecurity = onOpenSecurity,
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = topClearance, bottom = bottomClearance),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "卡包",
                    style = MaterialTheme.typography.displaySmall,
                    color = scheme.onBackground,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${cards.size} 张卡片",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    if (offlineMode) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = scheme.secondaryContainer,
                            contentColor = scheme.onSecondaryContainer,
                        ) {
                            Text(
                                text = "离线模式",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = searchVisible && cards.isNotEmpty(),
                enter = fadeIn(tween(180)) + expandVertically(tween(260)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(220)),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    singleLine = true,
                    placeholder = { Text("搜索备注、持卡人、发卡行或尾号") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = { query = "" },
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "清除搜索内容")
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = scheme.surface,
                        unfocusedContainerColor = scheme.surface,
                        focusedBorderColor = scheme.primary,
                        unfocusedBorderColor = scheme.outlineVariant,
                        focusedTextColor = scheme.onSurface,
                        unfocusedTextColor = scheme.onSurface,
                        cursorColor = scheme.primary,
                        focusedPlaceholderColor = scheme.onSurfaceVariant,
                        unfocusedPlaceholderColor = scheme.onSurfaceVariant,
                    ),
                )
            }

            if (cards.isNotEmpty() && kinds.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WalletFilterChip(
                        label = "全部",
                        selected = selectedKindId == null,
                        onClick = { selectedKindId = null },
                    )
                    kinds.forEach { kind ->
                        WalletFilterChip(
                            label = kind.displayName,
                            selected = selectedKindId == kind.id,
                            onClick = { selectedKindId = if (selectedKindId == kind.id) null else kind.id },
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = mode,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                transitionSpec = {
                    fadeIn(tween(240)) togetherWith fadeOut(tween(150))
                },
                label = "wallet-content",
            ) { currentMode ->
                when (currentMode) {
                    WalletContentMode.EMPTY -> EmptyWallet(onAddCard = onAddCard)
                    WalletContentMode.NO_MATCHES -> EmptySearch(onClear = clearFilters)
                    WalletContentMode.CARDS -> {
                        Column(Modifier.fillMaxWidth()) {
                            if (filteredCards.isNotEmpty()) {
                                HorizontalPager(
                                    state = pagerState,
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 24.dp),
                                    pageSpacing = 12.dp,
                                    beyondViewportPageCount = 1,
                                ) { page ->
                                    val card = filteredCards.getOrNull(page) ?: return@HorizontalPager
                                    CardFace(
                                        data = card.toFaceData(),
                                        catalog = catalog,
                                        resolver = resolver,
                                        modifier = Modifier
                                            .graphicsLayer {
                                                val offset = (page - pagerState.currentPage) + pagerState.currentPageOffsetFraction
                                                val depth = abs(offset).coerceAtMost(1.2f)
                                                val visibleScale = 1f - 0.075f * depth
                                                scaleX = visibleScale
                                                scaleY = visibleScale
                                                alpha = (1f - 0.42f * depth).coerceIn(0.35f, 1f)
                                                translationY = 12.dp.toPx() * depth
                                                rotationZ = (-offset.coerceIn(-1.2f, 1.2f)) * 2.2f
                                                cameraDistance = 14f * density
                                            }
                                            .clickable { onOpenCard(card.id) },
                                        customFaceBytes = card.customFaceId?.let(customFaces::get),
                                        issuerArtBytes = card.issuerId?.let(issuerArt::get),
                                        revealSensitive = false,
                                    )
                                }
                                WalletPageIndicator(
                                    count = filteredCards.size,
                                    current = pagerState.currentPage,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 14.dp),
                                )
                            }
                            AnimatedContent(
                                targetState = focusedUi,
                                modifier = Modifier.fillMaxWidth(),
                                transitionSpec = {
                                    (fadeIn(tween(240)) + slideInVertically(tween(280)) { it / 14 }) togetherWith
                                        (fadeOut(tween(130)) + slideOutVertically(tween(170)) { -it / 18 })
                                },
                                label = "focused-card",
                            ) { focused ->
                                if (focused != null) {
                                    FocusedCardSummary(
                                        ui = focused,
                                        catalog = catalog,
                                        onOpen = { onOpenCard(focused.card.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WalletFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = scheme.surface,
            labelColor = scheme.onSurfaceVariant,
            selectedContainerColor = scheme.primary,
            selectedLabelColor = scheme.onPrimary,
        ),
    )
}

@Composable
private fun WalletPageIndicator(count: Int, current: Int, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    if (count > 8) {
        Text(
            text = "第 ${current + 1} / $count 张",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = modifier,
        )
        return
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val selected = index == current
            val width by animateDpAsState(
                targetValue = if (selected) 22.dp else 6.dp,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                label = "pager-dot-width",
            )
            Box(
                modifier = Modifier
                    .width(width)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(if (selected) scheme.primary else scheme.outlineVariant),
            )
        }
    }
}

@Composable
private fun FocusedCardSummary(
    ui: FocusedCardUi,
    catalog: CardCatalog,
    onOpen: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val card = ui.card
    val issuer = card.issuerName?.takeIf { it.isNotBlank() }
        ?: catalog.issuer(card.issuerId)?.displayName
        ?: "未识别发卡行"
    val cardScheme = catalog.scheme(card.schemeId)?.displayName ?: "其他卡组织"
    val kind = catalog.kind(card.kindId)?.displayName ?: "银行卡"
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        shape = RoundedCornerShape(20.dp),
        color = scheme.surface,
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = card.label.ifBlank { "未命名卡片" },
                        style = MaterialTheme.typography.titleLarge,
                        color = scheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$issuer · $cardScheme",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = scheme.surfaceContainerHigh,
                    contentColor = scheme.onSurface,
                ) {
                    Text(
                        text = "•• ${CardNumberFormatter.lastFour(card.pan)}",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            if (card.notes.isNotBlank()) {
                Text(
                    text = card.notes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$kind · 第 ${ui.position} / ${ui.total} 张",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = onOpen,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                ) {
                    Text("查看详情", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun EmptyWallet(onAddCard: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(scheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.CreditCard,
                contentDescription = null,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(
            text = "还没有卡片",
            style = MaterialTheme.typography.headlineMedium,
            color = scheme.onBackground,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            text = "添加一张卡，卡号会加密保存在本机。",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = onAddCard,
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 0.dp),
            modifier = Modifier.padding(top = 8.dp).height(52.dp),
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("添加卡片", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun EmptySearch(onClear: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(scheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
        }
        Text(
            text = "没有匹配的卡片",
            style = MaterialTheme.typography.titleLarge,
            color = scheme.onBackground,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            text = "换一个关键词或卡种试试。",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onClear, shape = RoundedCornerShape(12.dp)) {
            Text("清除筛选", style = MaterialTheme.typography.labelLarge)
        }
    }
}
