package dev.lobha.remapper.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val NothingBlack = Color(0xFF0A0A0A)
private val Surface = Color(0xFF151515)
private val SurfaceHigh = Color(0xFF1F1F1F)
private val NothingRed = Color(0xFFFF4D4D)
private val Ink = Color(0xFFEDEDED)
private val InkDim = Color(0xFFA8A8A8)

private val colors = darkColorScheme(
    primary = NothingRed,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF3A0F0F),
    onPrimaryContainer = NothingRed,
    secondary = Ink,
    onSecondary = Color.Black,
    background = NothingBlack,
    onBackground = Ink,
    surface = Surface,
    onSurface = Ink,
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = InkDim,
    outline = Color(0xFF333333),
)

@Composable
fun RemapperTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
