package app.openpay.wallet.designsystem.glass

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val BaseTop = Color(0xFFF1F6FB)
private val BaseBottom = Color(0xFFE4EEF7)
private val GlowBlue = Color(0xFF9CCBFF)
private val GlowTeal = Color(0xFF8FE1D3)
private val GlowLilac = Color(0xFFCBBDFC)

/**
 * Low-saturation cold-mist background with slow breathing light pools. This is the Haze source;
 * glass panels on top sample it. Motion is intentionally very slow (20-26 second cycles).
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun LiquidBackground(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    animate: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "ambient-light")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 24_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ambient-phase",
    )
    val phaseTwo by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = (2 * PI + 0.4).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 31_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ambient-phase-two",
    )
    val motion = if (animate) 1f else 0f

    Box(modifier = modifier.fillMaxSize().background(BaseTop)) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(if (hazeState != null) Modifier.hazeSource(hazeState) else Modifier),
        ) {
            drawRect(
                brush = Brush.verticalGradient(listOf(BaseTop, BaseBottom)),
            )
            val minSide = size.minDimension
            drawGlow(
                color = GlowBlue,
                center = Offset(
                    x = size.width * (0.78f + 0.05f * sin(phase) * motion),
                    y = size.height * (0.16f + 0.025f * cos(phase) * motion),
                ),
                radius = minSide * (0.82f + 0.04f * sin(phaseTwo) * motion),
            )
            drawGlow(
                color = GlowTeal,
                center = Offset(
                    x = size.width * (0.10f + 0.06f * sin(phaseTwo) * motion),
                    y = size.height * (0.48f + 0.04f * cos(phaseTwo) * motion),
                ),
                radius = minSide * 0.78f,
            )
            drawGlow(
                color = GlowLilac,
                center = Offset(
                    x = size.width * (0.84f + 0.04f * cos(phase) * motion),
                    y = size.height * (0.86f + 0.03f * sin(phaseTwo) * motion),
                ),
                radius = minSide * 0.72f,
            )
            // A faint cool wash at the top keeps text contrast comfortable.
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                    startY = 0f,
                    endY = size.height * 0.42f,
                ),
            )
        }
        content()
    }
}

private fun DrawScope.drawGlow(color: Color, center: Offset, radius: Float) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                color.copy(alpha = 0.72f),
                color.copy(alpha = 0.32f),
                Color.Transparent,
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}
