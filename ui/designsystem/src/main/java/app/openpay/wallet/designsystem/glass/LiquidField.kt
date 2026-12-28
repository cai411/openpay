package app.openpay.wallet.designsystem.glass

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalInspectionMode

/**
 * Quiet paper background with three low-opacity tonal pools. They drift very slowly behind the
 * page so the floating glass has real color to refract without becoming a decorative hero.
 */
@Composable
fun LiquidField(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val motion = LocalGlassTier.current == GlassTier.FULL &&
        !LocalReduceMotion.current &&
        !LocalInspectionMode.current
    val transition = rememberInfiniteTransition(label = "liquid-field")
    val driftA = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "field-a",
    )
    val driftB = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 34_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "field-b",
    )
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(scheme.background)
        val a = if (motion) driftA.value else 0.32f
        val b = if (motion) driftB.value else 0.58f
        val w = size.width
        val h = size.height
        drawPool(
            color = scheme.tertiary,
            center = Offset(w * (0.84f + 0.08f * b), h * (0.13f + 0.055f * a)),
            radius = w * (0.82f + 0.06f * a),
            alpha = 0.08f,
        )
        drawPool(
            color = scheme.secondary,
            center = Offset(w * (0.12f + 0.10f * a), h * (0.45f + 0.07f * b)),
            radius = w * 0.94f,
            alpha = 0.055f,
        )
        drawPool(
            color = scheme.primary,
            center = Offset(w * (0.76f - 0.17f * b), h * (0.86f - 0.07f * a)),
            radius = w * 0.9f,
            alpha = 0.075f,
        )
    }
}

private fun DrawScope.drawPool(
    color: Color,
    center: Offset,
    radius: Float,
    alpha: Float,
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                color.copy(alpha = alpha),
                color.copy(alpha = alpha * 0.42f),
                color.copy(alpha = 0f),
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}
