package app.openpay.wallet.designsystem.card

import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openpay.wallet.designsystem.theme.OpenPayPalette
import app.openpay.wallet.designsystem.glass.GlassTier
import app.openpay.wallet.designsystem.glass.LocalReduceMotion
import app.openpay.wallet.designsystem.glass.LocalGlassTier
import app.openpay.wallet.domain.CardFaceTier
import app.openpay.wallet.domain.CardNumberFormatter
import app.openpay.wallet.domain.CardThemeResolver
import app.openpay.wallet.domain.ExpiryValidator
import app.openpay.wallet.model.CardCatalog
import app.openpay.wallet.model.CardDraft
import app.openpay.wallet.model.CardRecord
import app.openpay.wallet.model.CardThemeConfig
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class CardFaceData(
    val schemeId: String? = null,
    val kindId: String? = null,
    val issuerId: String? = null,
    val issuerName: String? = null,
    val pan: String = "",
    val expiryMonth: Int? = null,
    val expiryYear: Int? = null,
    val holderName: String = "",
    val label: String = "",
    val customFaceId: String? = null,
)

fun CardRecord.toFaceData(): CardFaceData = CardFaceData(
    schemeId = schemeId,
    kindId = kindId,
    issuerId = issuerId,
    issuerName = issuerName,
    pan = pan,
    expiryMonth = expiryMonth,
    expiryYear = expiryYear,
    holderName = holderName,
    label = label,
    customFaceId = customFaceId,
)

fun CardDraft.toFaceData(): CardFaceData = CardFaceData(
    schemeId = schemeId,
    kindId = kindId,
    issuerId = issuerId,
    issuerName = issuerName,
    pan = pan,
    expiryMonth = expiryMonth.toIntOrNull(),
    expiryYear = expiryYear.toIntOrNull()?.let { if (it in 0..99) 2000 + it else it },
    holderName = holderName,
    label = label,
    customFaceId = customFaceId,
)

/**
 * Renders a card face from the JSON theme registry. No bank name, palette or brand badge is
 * hard-coded here: the resolver in the domain layer maps issuer / scheme to a theme, and only
 * the final drawing happens in this composable.
 */
@Composable
fun CardFace(
    data: CardFaceData,
    catalog: CardCatalog,
    resolver: CardThemeResolver,
    modifier: Modifier = Modifier,
    customFaceBytes: ByteArray? = null,
    issuerArtBytes: ByteArray? = null,
    revealSensitive: Boolean = false,
) {
    val customBitmap = remember(customFaceBytes) { decodeBitmap(customFaceBytes) }
    val issuerBitmap = remember(issuerArtBytes) { decodeBitmap(issuerArtBytes) }
    val resolution = remember(data.customFaceId, customBitmap, data.issuerId, data.schemeId, resolver) {
        resolver.resolve(
            customFaceId = data.customFaceId,
            hasReadableCustomFace = customBitmap != null,
            issuerId = data.issuerId,
            schemeId = data.schemeId,
        )
    }
    val visualTheme: CardThemeConfig? = resolution.theme ?: remember(data.issuerId, data.schemeId, resolver) {
        resolver.resolve(null, false, data.issuerId, data.schemeId).theme
    }
    val activeBitmap: ImageBitmap? = when (resolution.tier) {
        CardFaceTier.CUSTOM_IMAGE -> customBitmap
        CardFaceTier.ISSUER_THEME -> issuerBitmap
        else -> null
    }
    val shape = RoundedCornerShape(24.dp)
    val cardMotion = LocalGlassTier.current == GlassTier.FULL &&
        !LocalReduceMotion.current &&
        !LocalInspectionMode.current
    val flow: State<Float>
    val drift: State<Float>
    if (cardMotion) {
        val transition = rememberInfiniteTransition(label = "card-liquid")
        flow = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 8_800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "card-flow",
        )
        drift = transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 13_500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "card-drift",
        )
    } else {
        // LITE tier and previews keep the same sculpted material, frozen at a flattering phase.
        flow = remember { mutableFloatStateOf(0.42f) }
        drift = remember { mutableFloatStateOf(0.85f) }
    }
    val glowAccent = remember(visualTheme?.id, visualTheme?.style?.glow) {
        parseHexColor(visualTheme?.style?.glow) ?: Color(0xFFDDEFFF)
    }
    val themeInk = if (visualTheme?.style?.ink == "dark" && activeBitmap == null) OpenPayPalette.Ink else Color.White
    val scheme = catalog.scheme(data.schemeId)
    val issuerDisplay = data.issuerName?.takeIf { it.isNotBlank() }
        ?: catalog.issuer(data.issuerId)?.displayName
    val brand = issuerDisplay
        ?: scheme?.displayName
        ?: data.label.takeIf { it.isNotBlank() }
        ?: "OPENPAY WALLET"
    val badge = scheme?.badgeText ?: visualTheme?.style?.badge ?: "CARD"
    val kindDisplay = catalog.kind(data.kindId)?.displayName
        ?: visualTheme?.style?.subtitle?.takeIf { it.isNotBlank() }
        ?: "BANK CARD"

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .shadow(
                elevation = 18.dp,
                shape = shape,
                ambientColor = glowAccent.copy(alpha = 0.42f),
                spotColor = Color(0x33436E9C),
                clip = false,
            )
            .clip(shape)
            .border(
                width = 1.3.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.94f),
                        Color.White.copy(alpha = 0.18f),
                        Color.White.copy(alpha = 0.52f),
                        glowAccent.copy(alpha = 0.72f),
                        Color.White.copy(alpha = 0.82f),
                    ),
                ),
                shape = shape,
            ),
    ) {
        val compact = maxWidth < 310.dp
        if (activeBitmap != null) {
            Image(
                bitmap = activeBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0x99091B2D),
                                Color(0x33091B2D),
                                Color(0xCC07131F),
                            ),
                        ),
                    ),
            )
            LiquidCardGloss(
                accent = glowAccent,
                flow = flow,
                drift = drift,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            ThemeBackground(
                theme = visualTheme,
                flow = flow,
                drift = drift,
                modifier = Modifier.matchParentSize(),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (compact) 15.dp else 19.dp, vertical = if (compact) 13.dp else 17.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = brand,
                        color = themeInk,
                        fontSize = if (compact) 15.sp else 17.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = kindDisplay,
                        color = themeInk.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        letterSpacing = 0.6.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badge,
                        color = Color.White,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                    )
                }
            }

            Text(
                text = if (revealSensitive) CardNumberFormatter.groupDigits(data.pan)
                else CardNumberFormatter.maskedPan(data.pan),
                color = themeInk,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = if (compact) 16.sp else 20.sp,
                lineHeight = if (compact) 22.sp else 26.sp,
                letterSpacing = if (compact) 0.8.sp else 1.4.sp,
                style = androidx.compose.ui.text.TextStyle(
                    fontFeatureSettings = "tnum",
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Medium,
                    fontSize = if (compact) 16.sp else 20.sp,
                    lineHeight = if (compact) 22.sp else 26.sp,
                    letterSpacing = if (compact) 0.8.sp else 1.4.sp,
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "持卡人",
                        color = themeInk.copy(alpha = 0.62f),
                        fontSize = 9.sp,
                        lineHeight = 12.sp,
                        letterSpacing = 0.5.sp,
                    )
                    Text(
                        text = data.holderName.trim().uppercase().takeIf { it.isNotBlank() } ?: "—",
                        color = themeInk,
                        fontSize = if (compact) 11.sp else 12.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "有效期",
                        color = themeInk.copy(alpha = 0.62f),
                        fontSize = 9.sp,
                        lineHeight = 12.sp,
                        letterSpacing = 0.5.sp,
                    )
                    val month = data.expiryMonth
                    val year = data.expiryYear
                    val expiryText = if (revealSensitive && month != null && year != null && month in 1..12) {
                        "%02d/%02d".format(month, year % 100)
                    } else {
                        "••/••"
                    }
                    Text(
                        text = expiryText,
                        color = themeInk,
                        fontSize = if (compact) 11.sp else 12.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.8.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeBackground(
    theme: CardThemeConfig?,
    flow: State<Float>,
    drift: State<Float>,
    modifier: Modifier = Modifier,
) {
    val colors = remember(theme?.id, theme?.style?.gradient) {
        theme?.style?.gradient?.mapNotNull(::parseHexColor).orEmpty()
            .ifEmpty { listOf(Color(0xFF25445F), Color(0xFF5F839E), Color(0xFFA9C5D8)) }
    }
    val glow = remember(theme?.id, theme?.style?.glow) {
        parseHexColor(theme?.style?.glow) ?: Color(0xFFDDEFFF)
    }
    val darkInk = theme?.style?.ink == "dark"
    Canvas(modifier = modifier) {
        val t = flow.value
        val orbit = drift.value
        val w = size.width
        val h = size.height
        val shortest = size.minDimension
        val deep = colors.first()
        val mid = colors.getOrElse(1) { deep }
        val light = colors.last()

        // Theme gradient is the deep glass body; all bright fluid colours are derived from it
        // plus the configured glow colour, so JSON remains the only source of brand palettes.
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(deep, mid, light),
                start = Offset(w * 0.10f, 0f),
                end = Offset(w * 0.90f, h),
            ),
            topLeft = Offset.Zero,
            size = size,
        )
        if (!darkInk) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0x44071322),
                        Color(0x99071322),
                    ),
                    startY = h * 0.36f,
                    endY = h,
                ),
                topLeft = Offset.Zero,
                size = size,
            )
        } else {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                    startY = 0f,
                    endY = h * 0.55f,
                ),
                topLeft = Offset.Zero,
                size = size,
            )
        }

        // Large translucent fluid lobe drifting through the top-right corner.
        val lobeA = Offset(
            x = w * (0.80f + 0.11f * sin(orbit)),
            y = h * (0.20f + 0.10f * cos(orbit)),
        )
        val radiusA = shortest * (0.66f + 0.055f * sin(orbit + 0.8f))
        val pathA = cardBlobPath(
            center = lobeA,
            radius = radiusA,
            phase = orbit * 1.25f + t * 0.9f,
            lobes = 3,
            amplitude = 0.13f,
            stretchX = 1.30f,
            stretchY = 0.86f,
        )
        drawPath(
            path = pathA,
            brush = Brush.radialGradient(
                colors = listOf(
                    glow.copy(alpha = 0.88f),
                    light.copy(alpha = 0.64f),
                    mid.copy(alpha = 0.24f),
                    Color.Transparent,
                ),
                center = lobeA,
                radius = radiusA * 1.48f,
            ),
        )

        // A second, slower lobe gathers at the bottom-left like heavy liquid light.
        val lobeB = Offset(
            x = w * (0.12f + 0.15f * cos(orbit + 0.4f)),
            y = h * (0.92f + 0.09f * sin(orbit * 0.92f)),
        )
        val radiusB = shortest * (0.55f + 0.045f * cos(orbit + 0.3f))
        val pathB = cardBlobPath(
            center = lobeB,
            radius = radiusB,
            phase = -orbit * 1.1f + t * 0.6f,
            lobes = 4,
            amplitude = 0.12f,
            stretchX = 1.28f,
            stretchY = 0.94f,
        )
        drawPath(
            path = pathB,
            brush = Brush.radialGradient(
                colors = listOf(
                    mid.copy(alpha = 0.62f),
                    glow.copy(alpha = 0.34f),
                    glow.copy(alpha = 0.10f),
                    Color.Transparent,
                ),
                center = lobeB,
                radius = radiusB * 1.42f,
            ),
        )

        // A third lobe slides through the middle, carrying the second gradient colour.
        val lobeC = Offset(
            x = w * (0.54f + 0.16f * sin(orbit * 0.85f + 1.2f)),
            y = h * (0.56f + 0.12f * cos(orbit * 0.9f)),
        )
        val radiusC = shortest * (0.34f + 0.035f * sin(orbit + 1.1f))
        val pathC = cardBlobPath(
            center = lobeC,
            radius = radiusC,
            phase = orbit * 1.5f - t * 0.7f,
            lobes = 5,
            amplitude = 0.11f,
            stretchX = 1.32f,
            stretchY = 0.80f,
        )
        drawPath(
            path = pathC,
            brush = Brush.radialGradient(
                colors = listOf(
                    glow.copy(alpha = 0.36f),
                    light.copy(alpha = 0.34f),
                    mid.copy(alpha = 0.18f),
                    Color.Transparent,
                ),
                center = lobeC,
                radius = radiusC * 1.45f,
            ),
        )

        // Wide luminous S-curve: the main travelling "liquid glass" reflection.
        val sweep = -w * 0.36f + w * 1.76f * t
        val band = Path().apply {
            moveTo(sweep - w * 0.14f, -h * 0.10f)
            cubicTo(
                sweep + w * 0.05f, h * 0.22f,
                sweep - w * 0.09f, h * 0.68f,
                sweep + w * 0.19f, h * 1.10f,
            )
        }
        drawPath(
            path = band,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.34f),
                    glow.copy(alpha = 0.26f),
                    Color.Transparent,
                ),
                start = Offset(sweep - shortest * 0.24f, 0f),
                end = Offset(sweep + shortest * 0.34f, shortest * 0.46f),
            ),
            style = Stroke(width = shortest * 0.155f, cap = StrokeCap.Round),
        )
        // Sharper companion ribbon for a wet double-edge highlight.
        val ribbon = Path().apply {
            moveTo(sweep + w * 0.02f, -h * 0.10f)
            cubicTo(
                sweep + w * 0.20f, h * 0.24f,
                sweep + w * 0.06f, h * 0.72f,
                sweep + w * 0.34f, h * 1.10f,
            )
        }
        drawPath(
            path = ribbon,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.58f),
                    glow.copy(alpha = 0.32f),
                    Color.Transparent,
                ),
                start = Offset(sweep, 0f),
                end = Offset(sweep + shortest * 0.62f, shortest * 0.36f),
            ),
            style = Stroke(width = shortest * 0.032f, cap = StrokeCap.Round),
        )

        // Curved top-edge specular arc, gently breathing with the orbit.
        val arcShift = w * (0.04f + 0.07f * sin(orbit + 0.5f))
        val arc = Path().apply {
            moveTo(w * 0.03f + arcShift, h * 0.18f)
            quadraticBezierTo(w * 0.28f + arcShift, -h * 0.03f, w * 0.63f + arcShift, h * 0.06f)
        }
        drawPath(
            path = arc,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.72f),
                    Color.White.copy(alpha = 0.28f),
                    Color.Transparent,
                ),
                startX = w * 0.03f + arcShift,
                endX = w * 0.70f + arcShift,
            ),
            style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round),
        )

        // Fine glass grain keeps the gradient from banding on large screens.
        val grainRadius = 1.dp.toPx()
        for (index in 0 until 46) {
            val x = ((index * 37) % 97) / 97f
            val y = ((index * 53) % 89) / 89f
            drawCircle(
                color = Color.White.copy(alpha = 0.032f),
                radius = grainRadius,
                center = Offset(w * x, h * y),
            )
        }
    }
}

/**
 * Gloss layer for user images and issuer artwork. It adds only light and colour derived from
 * the configured theme glow, leaving the underlying bitmap visible and unchanging.
 */
@Composable
private fun LiquidCardGloss(
    accent: Color,
    flow: State<Float>,
    drift: State<Float>,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val t = flow.value
        val orbit = drift.value
        val w = size.width
        val h = size.height
        val shortest = size.minDimension

        // Glossy bloom in the top-left corner.
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.34f),
                    accent.copy(alpha = 0.18f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.12f, h * 0.02f),
                radius = w * 0.62f,
            ),
            topLeft = Offset(-w * 0.30f, -h * 0.42f),
            size = Size(w * 1.06f, h * 0.94f),
        )
        // Travelling liquid reflection across the artwork.
        val sweep = -w * 0.36f + w * 1.72f * t
        val band = Path().apply {
            moveTo(sweep - w * 0.12f, -h * 0.08f)
            cubicTo(
                sweep + w * 0.06f, h * 0.24f,
                sweep - w * 0.07f, h * 0.68f,
                sweep + w * 0.16f, h * 1.08f,
            )
        }
        drawPath(
            path = band,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.30f),
                    accent.copy(alpha = 0.24f),
                    Color.Transparent,
                ),
                start = Offset(sweep - shortest * 0.24f, 0f),
                end = Offset(sweep + shortest * 0.32f, shortest * 0.46f),
            ),
            style = Stroke(width = shortest * 0.115f, cap = StrokeCap.Round),
        )
        // A bright bead of light sliding through the image layer.
        val bead = Offset(
            x = w * (0.24f + 0.32f * t),
            y = h * (0.26f + 0.09f * sin(orbit)),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.42f),
                    accent.copy(alpha = 0.16f),
                    Color.Transparent,
                ),
                center = bead,
                radius = shortest * 0.30f,
            ),
            radius = shortest * 0.30f,
            center = bead,
        )
        // Thin glint along the top edge.
        val glintStart = (w * t - w * 0.20f).coerceIn(0f, w)
        val glintEnd = (w * t + w * 0.16f).coerceIn(0f, w)
        if (glintEnd - glintStart > 2f) {
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.82f),
                        accent.copy(alpha = 0.46f),
                        Color.Transparent,
                    ),
                    startX = glintStart,
                    endX = glintEnd,
                ),
                start = Offset(glintStart, 2.2.dp.toPx()),
                end = Offset(glintEnd, 2.2.dp.toPx()),
                strokeWidth = 1.7.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun cardBlobPath(
    center: Offset,
    radius: Float,
    phase: Float,
    lobes: Int,
    amplitude: Float,
    stretchX: Float,
    stretchY: Float,
): Path {
    val samples = 30
    fun pointAt(index: Int): Offset {
        val angle = (2 * PI * index / samples).toFloat()
        val wobble = 1f + amplitude * sin(lobes * angle + phase) +
            amplitude * 0.55f * cos((lobes + 2) * angle - phase * 1.15f)
        val r = radius * wobble
        return Offset(
            x = center.x + cos(angle) * r * stretchX,
            y = center.y + sin(angle) * r * stretchY,
        )
    }
    fun midpoint(first: Offset, second: Offset): Offset =
        Offset((first.x + second.x) * 0.5f, (first.y + second.y) * 0.5f)

    val previous = pointAt(samples - 1)
    var current = pointAt(0)
    val path = Path()
    val start = midpoint(previous, current)
    path.moveTo(start.x, start.y)
    for (index in 0 until samples) {
        val next = pointAt((index + 1) % samples)
        val end = midpoint(current, next)
        path.quadraticBezierTo(current.x, current.y, end.x, end.y)
        current = next
    }
    path.close()
    return path
}

private fun decodeBitmap(bytes: ByteArray?): ImageBitmap? {
    if (bytes == null || bytes.isEmpty()) return null
    return try {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (error: Exception) {
        null
    }
}

internal fun parseHexColor(raw: String?): Color? {
    if (raw == null) return null
    val match = Regex("^#([0-9a-fA-F]{6})$").matchEntire(raw.trim()) ?: return null
    return try {
        Color(0xFF000000L or match.groupValues[1].toLong(16))
    } catch (error: Exception) {
        null
    }
}
