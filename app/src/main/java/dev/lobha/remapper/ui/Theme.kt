package dev.lobha.remapper.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Nothing OS palette: near-black canvas, graphite surfaces, one loud accent.
val NothingBlack = Color(0xFF070707)
val Graphite = Color(0xFF101010)
val GraphiteHigh = Color(0xFF1A1A1A)
val Hairline = Color(0xFF2B2B2B)
val NothingRed = Color(0xFFFF4438)
val Ink = Color(0xFFF2F2F2)
val InkDim = Color(0xFF9A9A9A)

// Light counterpart: paper canvas, white surfaces, deeper red for contrast on white.
val Paper = Color(0xFFF4F4F2)
val PaperSurface = Color(0xFFFFFFFF)
val PaperVariant = Color(0xFFECECEC)
val HairlineLight = Color(0xFFDCDCDC)
val InkLight = Color(0xFF111111)
val InkDimLight = Color(0xFF666666)
val NothingRedDark = Color(0xFFD92B20)

val GoodDark = Color(0xFF6EE787)
val GoodLight = Color(0xFF0F7A43)

/** The "everything is live" green, readable on both canvas colors. */
@Composable
fun goodColor(): Color = if (isSystemInDarkTheme()) GoodDark else GoodLight

private val darkColors = darkColorScheme(
    primary = NothingRed,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF3A0F0B),
    onPrimaryContainer = Color(0xFFFFB4AB),
    secondary = Ink,
    onSecondary = Color.Black,
    secondaryContainer = GraphiteHigh,
    onSecondaryContainer = Ink,
    tertiary = GoodDark,
    onTertiary = Color.Black,
    background = NothingBlack,
    onBackground = Ink,
    surface = Graphite,
    onSurface = Ink,
    surfaceVariant = GraphiteHigh,
    onSurfaceVariant = InkDim,
    surfaceTint = NothingRed,
    inverseSurface = Ink,
    inverseOnSurface = NothingBlack,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    outline = Hairline,
    outlineVariant = Color(0xFF1D1D1D),
    scrim = Color.Black,
)

private val lightColors = lightColorScheme(
    primary = NothingRedDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFDE8E5),
    onPrimaryContainer = Color(0xFF7A130C),
    secondary = InkLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8E8E8),
    onSecondaryContainer = InkLight,
    tertiary = GoodLight,
    onTertiary = Color.White,
    background = Paper,
    onBackground = InkLight,
    surface = PaperSurface,
    onSurface = InkLight,
    surfaceVariant = PaperVariant,
    onSurfaceVariant = InkDimLight,
    surfaceTint = NothingRedDark,
    inverseSurface = Color(0xFF111111),
    inverseOnSurface = Paper,
    error = Color(0xFFB3261E),
    onError = Color.White,
    outline = HairlineLight,
    outlineVariant = Color(0xFFE4E4E4),
    scrim = Color.Black,
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

private val typography = Typography(
    headlineLarge = TextStyle(
        fontSize = 34.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-1).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelSmall = TextStyle(
        fontSize = 10.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp,
    ),
)

@Composable
fun RemapperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColors else lightColors,
        shapes = shapes,
        typography = typography,
        content = content,
    )
}
