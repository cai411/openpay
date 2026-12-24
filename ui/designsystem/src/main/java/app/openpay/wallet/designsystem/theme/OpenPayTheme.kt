package app.openpay.wallet.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Cold-mist palette used across the app. Theme colors for card faces come from JSON, not here. */
object OpenPayPalette {
    val Ink = Color(0xFF101B2D)
    val InkSoft = Color(0xFF34445C)
    val Muted = Color(0xFF667A92)
    val Mist = Color(0xFFF2F7FB)
    val Glass = Color(0xFFF8FBFF)
    val GlassFallback = Color(0xFFEDF4FA)
    val AccentBlue = Color(0xFF2D5F8F)
    val GlassBlue = Color(0xFF8CC8FF)
    val Teal = Color(0xFF72D6C8)
    val Lavender = Color(0xFFD8CAFF)
    val Hairline = Color(0x26101B2D)
    val Positive = Color(0xFF2B7A67)
    val Warning = Color(0xFF9A5A1F)
    val Danger = Color(0xFFA23B45)
    val DangerSoft = Color(0xFFFFE9EB)
}

private val OpenPayColorScheme = lightColorScheme(
    primary = OpenPayPalette.Ink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E9FA),
    onPrimaryContainer = OpenPayPalette.Ink,
    secondary = OpenPayPalette.AccentBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDEEF6),
    onSecondaryContainer = OpenPayPalette.Ink,
    tertiary = OpenPayPalette.Positive,
    background = OpenPayPalette.Mist,
    onBackground = OpenPayPalette.Ink,
    surface = OpenPayPalette.GlassFallback,
    onSurface = OpenPayPalette.Ink,
    surfaceVariant = Color(0xFFE4EDF5),
    onSurfaceVariant = OpenPayPalette.InkSoft,
    outline = Color(0xFF9AABBC),
    outlineVariant = Color(0xFFD5E0EB),
    error = OpenPayPalette.Danger,
    onError = Color.White,
    errorContainer = OpenPayPalette.DangerSoft,
    onErrorContainer = OpenPayPalette.Danger,
)

private val OpenPayTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 25.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
)

private val OpenPayShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

@Composable
fun OpenPayTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OpenPayColorScheme,
        typography = OpenPayTypography,
        shapes = OpenPayShapes,
        content = content,
    )
}
