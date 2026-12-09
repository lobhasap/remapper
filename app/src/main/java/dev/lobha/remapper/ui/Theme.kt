package dev.lobha.remapper.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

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

/** Semantic hairline tokens: the repeated fill+border pair on cards and pills. */
@Composable
internal fun hairlineFill(): Color =
    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f)

@Composable
internal fun hairlineBorder(): Color =
    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

/** Terminal-style command boxes stay black with dim text in both themes. */
internal val CommandBoxBackground: Color = Color.Black
internal val CommandBoxForeground: Color = InkDim

/** Hero gradient stops per theme. */
@Composable
internal fun heroGradientStops(): List<Color> = if (isSystemInDarkTheme()) {
    listOf(Color(0xFF1E1E1E), Color(0xFF0B0B0B))
} else {
    listOf(Color.White, Color(0xFFE9E9E9))
}

/** Hero aura strength per theme. */
@Composable
internal fun heroAuraAlpha(): Float = if (isSystemInDarkTheme()) 0.16f else 0.10f

/** Switch colors per theme (checked track/border are primary in both). */
@Composable
internal fun switchCheckedThumb(): Color =
    if (isSystemInDarkTheme()) Color.Black else Color.White

@Composable
internal fun switchUncheckedThumb(): Color =
    if (isSystemInDarkTheme()) Color(0xFF8A8A8A) else Color.White

@Composable
internal fun switchUncheckedTrack(): Color =
    if (isSystemInDarkTheme()) Color(0xFF232323) else Color(0xFFDDDDDD)

@Composable
internal fun switchUncheckedBorder(): Color =
    if (isSystemInDarkTheme()) Color(0xFF3A3A3A) else Color(0xFFC6C6C6)

/** The "off" status dot color per theme. */
@Composable
internal fun statusOffColor(): Color =
    if (isSystemInDarkTheme()) Color(0xFF4A4A4A) else MaterialTheme.colorScheme.onSurfaceVariant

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

@Composable
fun RemapperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColors else lightColors,
        content = content,
    )
}
