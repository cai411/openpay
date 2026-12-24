package app.openpay.wallet.designsystem.glass

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.openpay.wallet.designsystem.theme.OpenPayPalette
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

enum class GlassTier { FULL, LITE }

val LocalHazeState: ProvidableCompositionLocal<HazeState?> = staticCompositionLocalOf { null }
val LocalGlassTier: ProvidableCompositionLocal<GlassTier> = staticCompositionLocalOf { GlassTier.FULL }

/** Low-RAM devices and API < 31 use the opaque frosted fallback; layout and function are unchanged. */
@Composable
fun rememberGlassTier(): GlassTier {
    val context = androidx.compose.ui.platform.LocalContext.current
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isLowRam(context)) {
        GlassTier.FULL
    } else {
        GlassTier.LITE
    }
}

private fun isLowRam(context: Context): Boolean {
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    return activityManager?.isLowRamDevice == true
}

/**
 * Liquid-glass material: Haze backdrop blur + a translucent cold tint + a single hairline
 * highlight border. LITE tier (or previews without a HazeState) draws a solid frosted surface.
 * Deliberately no looping shimmer, scan line, thick drop shadow or neon glow.
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(26.dp),
    tint: Color = OpenPayPalette.Glass.copy(alpha = 0.56f),
    contentPadding: PaddingValues = PaddingValues(18.dp),
    tier: GlassTier = LocalGlassTier.current,
    hazeState: HazeState? = LocalHazeState.current,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val fallback = OpenPayPalette.GlassFallback.copy(alpha = 0.94f)
    val shapeModifier = Modifier.clip(shape)
    val materialModifier = if (tier == GlassTier.FULL && hazeState != null) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = tint,
                tints = listOf(HazeTint(tint.copy(alpha = 0.72f))),
                blurRadius = 26.dp,
                noiseFactor = 0.035f,
                fallbackTint = HazeTint(fallback),
            ),
        )
    } else {
        Modifier.background(fallback)
    }
    val edge = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.9f),
            Color.White.copy(alpha = 0.16f),
            Color.White.copy(alpha = 0.42f),
        ),
    )
    val clickModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Column(
        modifier = modifier
            .then(shapeModifier)
            .then(materialModifier)
            .then(clickModifier)
            .border(width = 1.dp, brush = edge, shape = shape)
            .padding(contentPadding),
        content = content,
    )
}

/** Convenience for inline tinted overlays that do not need Haze (e.g. inside ime-free keypads). */
val GlassHairline: Brush
    get() = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = 0.85f),
            Color.White.copy(alpha = 0.2f),
            Color.White.copy(alpha = 0.4f),
        ),
    )
