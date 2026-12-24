package app.openpay.wallet.designsystem.card

import android.graphics.BitmapFactory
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openpay.wallet.designsystem.theme.OpenPayPalette
import app.openpay.wallet.domain.CardFaceTier
import app.openpay.wallet.domain.CardNumberFormatter
import app.openpay.wallet.domain.CardThemeResolver
import app.openpay.wallet.domain.ExpiryValidator
import app.openpay.wallet.model.CardCatalog
import app.openpay.wallet.model.CardDraft
import app.openpay.wallet.model.CardRecord
import app.openpay.wallet.model.CardThemeConfig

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
                elevation = 12.dp,
                shape = shape,
                ambientColor = Color(0x33436E9C),
                spotColor = Color(0x22436E9C),
                clip = false,
            )
            .clip(shape)
            .border(1.dp, Color.White.copy(alpha = 0.48f), shape),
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
        } else {
            ThemeBackground(
                theme = visualTheme,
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
private fun ThemeBackground(theme: CardThemeConfig?, modifier: Modifier = Modifier) {
    val colors = remember(theme?.id, theme?.style?.gradient) {
        theme?.style?.gradient?.mapNotNull(::parseHexColor).orEmpty()
            .ifEmpty { listOf(Color(0xFF25445F), Color(0xFF5F839E), Color(0xFFA9C5D8)) }
    }
    val glow = remember(theme?.id, theme?.style?.glow) {
        parseHexColor(theme?.style?.glow) ?: Color(0xFFDDEFFF)
    }
    val darkInk = theme?.style?.ink == "dark"
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.linearGradient(
                colors = colors,
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
            topLeft = Offset.Zero,
            size = size,
        )
        val glowCenter = Offset(size.width * 0.84f, size.height * 0.08f)
        val glowRadius = size.width * 0.68f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glow.copy(alpha = 0.58f), glow.copy(alpha = 0.14f), Color.Transparent),
                center = glowCenter,
                radius = glowRadius,
            ),
            radius = glowRadius,
            center = glowCenter,
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.07f),
            radius = size.height * 0.64f,
            center = Offset(size.width * 0.02f, size.height * 1.08f),
        )
        val sheen = Path().apply {
            moveTo(size.width * 0.34f, 0f)
            lineTo(size.width * 0.48f, 0f)
            lineTo(size.width * 0.17f, size.height)
            lineTo(size.width * 0.03f, size.height)
            close()
        }
        drawPath(sheen, color = Color.White.copy(alpha = 0.055f))
        val grainRadius = 1.dp.toPx()
        for (index in 0 until 46) {
            val x = ((index * 37) % 97) / 97f
            val y = ((index * 53) % 89) / 89f
            drawCircle(
                color = Color.White.copy(alpha = 0.03f),
                radius = grainRadius,
                center = Offset(size.width * x, size.height * y),
            )
        }
        if (!darkInk) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color(0x66071322)),
                    startY = size.height * 0.42f,
                    endY = size.height,
                ),
                topLeft = Offset.Zero,
                size = size,
            )
        } else {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                    startY = 0f,
                    endY = size.height * 0.55f,
                ),
                topLeft = Offset.Zero,
                size = size,
            )
        }
    }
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
