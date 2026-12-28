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

/**
 * Paper-and-petrol palette. Screen code reads colors from MaterialTheme; this object exists for
 * the older secondary screens and card-face defaults that still share the same tokens.
 */
object OpenPayPalette {
    val Ink = Color(0xFF161D1C)
    val InkSoft = Color(0xFF404A48)
    val Muted = Color(0xFF68736F)
    val Mist = Color(0xFFF4F3EE)
    val Glass = Color(0xFFFCFCF9)
    val GlassFallback = Color(0xFFEFEEE8)
    val AccentBlue = Color(0xFF075D62)
    val GlassBlue = Color(0xFFD9ECE8)
    val Teal = Color(0xFF0A6964)
    val Lavender = Color(0xFFE8E3D6)
    val Hairline = Color(0x24161D1C)
    val Positive = Color(0xFF1D6A4D)
    val Warning = Color(0xFF895717)
    val Danger = Color(0xFFA0363A)
    val DangerSoft = Color(0xFFF8E4E3)
}

private val OpenPayColorScheme = lightColorScheme(
    primary = OpenPayPalette.AccentBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD2ECE7),
    onPrimaryContainer = Color(0xFF073B3E),
    inversePrimary = Color(0xFF8FDDD7),
    secondary = Color(0xFF4E6665),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDEBE8),
    onSecondaryContainer = Color(0xFF183433),
    tertiary = Color(0xFF6B5A2F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF1E6C9),
    onTertiaryContainer = Color(0xFF3F3210),
    background = OpenPayPalette.Mist,
    onBackground = OpenPayPalette.Ink,
    surface = OpenPayPalette.Glass,
    onSurface = OpenPayPalette.Ink,
    surfaceVariant = Color(0xFFE7E8E1),
    onSurfaceVariant = OpenPayPalette.InkSoft,
    surfaceTint = OpenPayPalette.AccentBlue,
    inverseSurface = Color(0xFF2C3432),
    inverseOnSurface = Color(0xFFF0F3EF),
    error = OpenPayPalette.Danger,
    onError = Color.White,
    errorContainer = OpenPayPalette.DangerSoft,
    onErrorContainer = Color(0xFF4E1014),
    outline = Color(0xFF707B76),
    outlineVariant = Color(0xFFD2D7D0),
    scrim = Color(0xFF0E1615),
    surfaceBright = Color(0xFFFCFCF9),
    surfaceDim = Color(0xFFDEDFD6),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8F7F2),
    surfaceContainer = Color(0xFFF2F1EB),
    surfaceContainerHigh = Color(0xFFECEBE4),
    surfaceContainerHighest = Color(0xFFE5E6DE),
)

private val OpenPayTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.1).sp,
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
        fontWeight = FontWeight.SemiBold,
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
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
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
