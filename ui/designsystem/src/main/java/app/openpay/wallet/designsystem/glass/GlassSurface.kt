package app.openpay.wallet.designsystem.glass

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow

/** FULL enables lens refraction on API 33+; LITE uses blur only, or a solid surface below API 31. */
enum class GlassTier { FULL, LITE }

enum class GlassTab { WALLET, SECURITY }

val LocalGlassTier = staticCompositionLocalOf { GlassTier.LITE }
val LocalReduceMotion = staticCompositionLocalOf { false }
val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Neutral hairline kept for secondary components that pre-date MaterialTheme color roles. */
val GlassHairline: Color = Color(0xFFD2D7D0)

@Composable
fun rememberGlassTier(): GlassTier {
    val context = LocalContext.current
    return remember(context) {
        val lowRam = (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !lowRam) GlassTier.FULL else GlassTier.LITE
    }
}

@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) <= 0.01f
        }.getOrDefault(false)
    }
}

@Composable
fun glassContentTopPadding(extra: Dp = 0.dp): Dp =
    WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 72.dp + extra

@Composable
fun glassBottomInset(): Dp =
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * One recorded layer per screen. The page and its quiet liquid field are recorded together;
 * floating controls are placed in the slots afterwards and are the only Backdrop consumers.
 */
@Composable
fun GlassScreen(
    modifier: Modifier = Modifier,
    topBar: @Composable BoxScope.() -> Unit = {},
    bottomBar: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = rememberLayerBackdrop()
    val background = MaterialTheme.colorScheme.background
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
        Box(modifier = modifier.fillMaxSize().background(background)) {
            Box(Modifier.matchParentSize().layerBackdrop(backdrop)) {
                LiquidField(Modifier.matchParentSize())
                Box(Modifier.matchParentSize()) { content() }
            }
            topBar()
            bottomBar()
        }
    }
}

/**
 * Functional liquid glass: Backdrop samples a sibling layer, then applies a saturation lift,
 * thin blur, curved-edge lens refraction, dispersion, directional highlight, and press squish.
 * Callers must place it in a GlassScreen overlay slot, never inside the recorded content.
 */
@Composable
fun LiquidGlass(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    containerColor: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.50f),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    fallbackColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    enabled: Boolean = true,
    depthDp: Dp = 11.dp,
    refractionDp: Dp = 22.dp,
    blurDp: Dp = 1.6.dp,
    chromaticAberration: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reduceMotion = LocalReduceMotion.current
    val pressState = animateFloatAsState(
        targetValue = if (pressed && enabled && onClick != null) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "glass-press",
    )
    val backdrop = LocalGlassBackdrop.current
    val tier = LocalGlassTier.current
    val inPreview = LocalInspectionMode.current
    val canRender = backdrop != null && !inPreview && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = LocalIndication.current,
            enabled = enabled,
            onClickLabel = onClickLabel,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    val shownContentColor = if (enabled) contentColor else MaterialTheme.colorScheme.onSurfaceVariant

    if (!canRender) {
        val background = if (enabled) fallbackColor else MaterialTheme.colorScheme.surfaceContainerHighest
        Box(
            modifier = modifier
                .clip(shape)
                .background(background)
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape)
                .then(clickModifier)
                .padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides shownContentColor) { content() }
        }
        return
    }

    val sheenTransition = rememberInfiniteTransition(label = "glass-sheen")
    val sheen = sheenTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "glass-sheen-phase",
    )
    val animateSheen = tier == GlassTier.FULL && !reduceMotion && !inPreview
    val shadowBase = if (containerColor.alpha > 0.70f) 0.20f else 0.12f

    Box(
        modifier = modifier
            .drawBackdrop(
                backdrop = backdrop!!,
                shape = { shape },
                effects = {
                    val pressure = pressState.value
                    colorControls(saturation = 1.08f, contrast = 1.03f)
                    blur(radius = blurDp.toPx() + pressure * 0.35.dp.toPx())
                    if (tier == GlassTier.FULL) {
                        lens(
                            refractionHeight = depthDp.toPx() + pressure * 2.dp.toPx(),
                            refractionAmount = refractionDp.toPx() + pressure * 5.dp.toPx(),
                            depthEffect = true,
                            chromaticAberration = chromaticAberration,
                        )
                    }
                },
                highlight = {
                    Highlight(
                        width = 1.dp,
                        blurRadius = 0.45.dp,
                        alpha = 0.95f,
                        style = HighlightStyle.Default(
                            color = Color.White.copy(alpha = (0.56f + 0.26f * pressState.value).coerceAtMost(1f)),
                            angle = 42f,
                            falloff = 1.05f,
                        ),
                    )
                },
                shadow = {
                    Shadow(
                        radius = 14.dp,
                        offset = DpOffset(0.dp, 4.dp),
                        color = Color(0xFF0F1F1D).copy(alpha = shadowBase + 0.04f * pressState.value),
                    )
                },
                layerBlock = {
                    val pressure = pressState.value
                    scaleX = 1f - 0.025f * pressure
                    scaleY = 1f - 0.018f * pressure
                    translationY = 1.dp.toPx() * pressure
                },
                onDrawSurface = {
                    drawRect(containerColor)
                    drawLiquidFilm(
                        sheen = sheen,
                        press = pressState,
                        animate = animateSheen,
                    )
                },
            )
            .then(clickModifier)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides shownContentColor) { content() }
    }
}

private fun DrawScope.drawLiquidFilm(
    sheen: State<Float>,
    press: State<Float>,
    animate: Boolean,
) {
    val pressure = press.value
    // A light-catching top film and a faint valley at the bottom give the tint depth.
    drawRect(
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.15f + 0.07f * pressure),
            0.46f to Color.Transparent,
            1f to Color(0xFF0D1B19).copy(alpha = 0.035f),
        ),
    )
    if (animate) {
        val progress = (sheen.value + 0.16f) % 1f
        val bandWidth = size.width * 0.44f
        val startX = -bandWidth + (size.width + bandWidth * 2f) * progress
        val slant = size.height * 0.72f
        drawRect(
            Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.09f + 0.10f * pressure),
                    Color.Transparent,
                ),
                start = Offset(startX, slant),
                end = Offset(startX + bandWidth, -slant * 0.08f + size.height * 0.08f),
            ),
        )
    }
}

/** Solid Material card for content. Cards, form groups and list rows stay opaque and readable. */
@Composable
fun ContentPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    color: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = color,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

/**
 * Legacy content surface retained under its old name so secondary screens compile unchanged.
 * It is deliberately a solid Material surface, not a Backdrop consumer.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val color = MaterialTheme.colorScheme.surface
    val contentColor = MaterialTheme.colorScheme.onSurface
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = color,
            contentColor = contentColor,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = border,
        ) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = color,
            contentColor = contentColor,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = border,
        ) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    }
}

@Composable
fun GlassTopBar(
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    backContentDescription: String = "返回",
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            GlassIconButton(
                icon = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = backContentDescription,
                onClick = onBack,
            )
        }
        Spacer(Modifier.weight(1f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            content = actions,
        )
    }
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    LiquidGlass(
        modifier = modifier.size(48.dp),
        shape = RoundedCornerShape(50),
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.46f),
        contentColor = tint,
        fallbackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        onClick = onClick,
        enabled = enabled,
        depthDp = 8.dp,
        refractionDp = 18.dp,
        blurDp = 1.3.dp,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** The single tinted floating action on a screen. */
@Composable
fun GlassPrimaryAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val contentColor = if (enabled) scheme.onPrimary else scheme.onSurfaceVariant
    LiquidGlass(
        modifier = modifier.height(56.dp),
        shape = RoundedCornerShape(50),
        containerColor = if (enabled) scheme.primary.copy(alpha = 0.88f) else scheme.surfaceContainerHigh.copy(alpha = 0.9f),
        contentColor = contentColor,
        fallbackColor = if (enabled) scheme.primary else scheme.surfaceContainerHighest,
        contentPadding = PaddingValues(horizontal = 20.dp),
        onClick = onClick,
        enabled = enabled,
        depthDp = 12.dp,
        refractionDp = 24.dp,
        blurDp = 1.8.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
            }
            Text(text = text, style = MaterialTheme.typography.labelLarge, color = contentColor)
        }
    }
}

@Composable
fun GlassNavigationBar(
    selected: GlassTab,
    onWallet: () -> Unit,
    onSecurity: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    LiquidGlass(
        modifier = modifier.fillMaxWidth().height(64.dp),
        shape = RoundedCornerShape(28.dp),
        containerColor = scheme.surface.copy(alpha = 0.54f),
        contentColor = scheme.onSurface,
        fallbackColor = scheme.surfaceContainer,
        contentPadding = PaddingValues(4.dp),
        depthDp = 12.dp,
        refractionDp = 24.dp,
        blurDp = 1.8.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassTabItem(
                label = "卡包",
                selected = selected == GlassTab.WALLET,
                outlinedIcon = Icons.Outlined.AccountBalanceWallet,
                filledIcon = Icons.Filled.AccountBalanceWallet,
                onClick = onWallet,
                modifier = Modifier.weight(1f).fillMaxSize(),
            )
            GlassTabItem(
                label = "安全",
                selected = selected == GlassTab.SECURITY,
                outlinedIcon = Icons.Outlined.Shield,
                filledIcon = Icons.Filled.Shield,
                onClick = onSecurity,
                modifier = Modifier.weight(1f).fillMaxSize(),
            )
        }
    }
}

@Composable
private fun GlassTabItem(
    label: String,
    selected: Boolean,
    outlinedIcon: ImageVector,
    filledIcon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val container by animateColorAsState(
        targetValue = if (selected) scheme.primary else Color.Transparent,
        animationSpec = if (reduceMotion) snap() else tween(240),
        label = "tab-container",
    )
    val content by animateColorAsState(
        targetValue = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
        animationSpec = if (reduceMotion) snap() else tween(240),
        label = "tab-content",
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(container)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
            )
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (selected) filledIcon else outlinedIcon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(21.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(text = label, style = MaterialTheme.typography.labelLarge, color = content)
    }
}
