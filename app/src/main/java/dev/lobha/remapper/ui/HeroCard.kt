package dev.lobha.remapper.ui

import androidx.compose.runtime.setValue
import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lobha.remapper.service.AppRuntime
import dev.lobha.remapper.service.GestureStatus
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lobha.remapper.TriggerEvent
import android.text.format.DateFormat as AndroidDateFormat
import dev.lobha.remapper.AppFormatters
import java.util.Locale

/** 5-row dot-matrix glyph for one character (3 cols wide, m is 5). Unknown chars are blank. */
internal fun dotGlyphFor(ch: Char): List<String> = when (ch) {
    '0' -> listOf("111", "101", "101", "101", "111")
    '1' -> listOf("010", "110", "010", "010", "111")
    '2' -> listOf("111", "001", "111", "100", "111")
    '3' -> listOf("111", "001", "111", "001", "111")
    '4' -> listOf("101", "101", "111", "001", "001")
    '5' -> listOf("111", "100", "111", "001", "111")
    '6' -> listOf("111", "100", "111", "101", "111")
    '7' -> listOf("111", "001", "001", "010", "010")
    '8' -> listOf("111", "101", "111", "101", "111")
    '9' -> listOf("111", "101", "111", "001", "111")
    'r' -> listOf("111", "101", "100", "100", "100")
    'e' -> listOf("011", "101", "111", "100", "011")
    'm' -> listOf("10101", "11111", "10101", "10101", "10101")
    'a' -> listOf("011", "101", "111", "101", "101")
    'p' -> listOf("111", "101", "111", "100", "100")
    'R' -> listOf("111", "101", "111", "110", "101")
    'E' -> listOf("111", "100", "111", "100", "111")
    'M' -> listOf("10001", "11011", "10101", "10001", "10001")
    'A' -> listOf("010", "101", "111", "101", "101")
    'P' -> listOf("111", "101", "111", "100", "100")
    else -> listOf("000", "000", "000", "000", "000")
}

/** Total dot-grid width of [text] in pitch units (1 unit gap between glyphs). */
internal fun dotTextUnits(text: String): Int {
    if (text.isEmpty()) return 0
    return text.sumOf { dotGlyphFor(it).first().length } + (text.length - 1)
}

/** Renders [text] in the same 5-row dot matrix as the scan digits ("250" format). */
@Composable
internal fun DotText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    pitchDp: Float = 7f,
) {
    val pitch = pitchDp.dp
    Canvas(
        modifier
            .size(width = pitch * dotTextUnits(text), height = pitch * 5)
            .semantics { contentDescription = text },
    ) {
        val step = pitch.toPx()
        val side = step * 0.68f
        var offsetUnits = 0
        text.forEach { ch ->
            val pattern = dotGlyphFor(ch)
            pattern.forEachIndexed { row, bits ->
                bits.forEachIndexed { col, bit ->
                    if (bit == '1') {
                        val centerX = ((offsetUnits + col) * step) + step / 2
                        val centerY = row * step + step / 2
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(centerX - side / 2, centerY - side / 2),
                            size = Size(side, side),
                            cornerRadius = CornerRadius(side * 0.22f, side * 0.22f),
                        )
                    }
                }
            }
            offsetUnits += pattern.first().length + 1
        }
    }
}

@Composable
internal fun DotDigits(value: Int, color: Color, label: String = "Scan code $value") {
    val digits = value.toString()
    val pitch = 3.4.dp
    Canvas(
        Modifier
            .size(width = pitch * (digits.length * 4 - 1), height = pitch * 5)
            .semantics { contentDescription = label },
    ) {
        val step = pitch.toPx()
        val r = 1.15.dp.toPx()
        digits.forEachIndexed { digitIndex, ch ->
            // Shared glyph table (dotGlyphFor): digit glyphs are 3-wide,
            // matching the width formula above; unknown chars render blank.
            val pattern = dotGlyphFor(ch)
            pattern.forEachIndexed { row, bits ->
                bits.forEachIndexed { col, bit ->
                    if (bit == '1') {
                        drawCircle(
                            color,
                            r,
                            Offset(((digitIndex * 4) + col) * step + step / 2, row * step + step / 2),
                        )
                    }
                }
            }
        }
    }
}

internal enum class BrandSquareRole { Bar, Press }

/** One square of the brand mark, in a 100x100 canvas. */
internal data class BrandSquare(
    val centerX: Float,
    val centerY: Float,
    val size: Float,
    val cornerRadius: Float,
    val role: BrandSquareRole,
)

/**
 * T2 brand geometry: a white 4-square bar (the side key) with 2 press
 * squares beside its middle. Inverted S4 proportions, sharp corners.
 * The same mark (scaled) is the launcher icon; monochrome it is the QS tile.
 */
internal fun brandSquares(): List<BrandSquare> {
    val square = 13f
    val radius = 1.5f
    val bar = listOf(28f, 44f, 60f, 76f).map { y ->
        BrandSquare(38f, y, square, radius, BrandSquareRole.Bar)
    }
    val press = listOf(44f, 60f).map { y ->
        BrandSquare(64f, y, square, radius, BrandSquareRole.Press)
    }
    return bar + press
}

@Composable
internal fun BrandMark(modifier: Modifier = Modifier) {
    val barColor = MaterialTheme.colorScheme.onSurface
    val pressColor = MaterialTheme.colorScheme.primary
    Canvas(
        modifier
            .size(54.dp)
            .semantics { contentDescription = "Remapper logo" },
    ) {
        val scale = size.width / 100f
        brandSquares().forEach { square ->
            val side = square.size * scale
            drawRoundRect(
                color = if (square.role == BrandSquareRole.Press) pressColor else barColor,
                topLeft = Offset(
                    x = (square.centerX * scale) - (side / 2),
                    y = (square.centerY * scale) - (side / 2),
                ),
                size = Size(side, side),
                cornerRadius = CornerRadius(
                    x = square.cornerRadius * scale,
                    y = square.cornerRadius * scale,
                ),
            )
        }
    }
}


/** One ready-to-render ticker line: label, formatted time, fade alpha. */
internal data class TickerRow(
    val label: String,
    val timeText: String,
    val alpha: Float,
)

/** Derives the hero ticker rows from recent events. Pure given a formatter. */
internal fun tickerRows(
    events: List<TriggerEvent>,
    formatTime: (Long) -> String,
): List<TickerRow> {
    val alphas = listOf(0.85f, 0.5f, 0.32f)
    return events.take(3).mapIndexed { index, event ->
        TickerRow(
            label = event.label,
            timeText = formatTime(event.at),
            alpha = alphas.getOrElse(index) { 0.32f },
        )
    }
}

@Composable
internal fun HeroCard(
    accessibilityOn: Boolean,
    gestureStatus: GestureStatus,
    scanCode: Int,
) {
    // Collected here, not by the screen root, so a key event recomposes only
    // this card instead of the whole screen.
    val recentTriggers by AppRuntime.instance.recentTriggers.collectAsStateWithLifecycle()
    val latestEvent = recentTriggers.firstOrNull()
    val context = LocalContext.current
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    val ink = MaterialTheme.colorScheme.onSurface

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(colors = heroGradientStops()),
            )
            .border(1.dp, hairlineBorder(), RoundedCornerShape(24.dp)),
    ) {
        // A faint blueprint grid behind the hero content, like graph
        // paper on a technical drawing (both themes). The path is built
        // once per size in drawWithCache and replayed as a single draw,
        // instead of re-running dozens of drawLine calls per recomposition.
        Canvas(
            Modifier
                .matchParentSize()
                .drawWithCache {
                    val step = 26.dp.toPx()
                    val strokeWidth = 1.dp.toPx()
                    val gridPath = Path().apply {
                        var x = step
                        while (x < size.width) {
                            moveTo(x, 0f)
                            lineTo(x, size.height)
                            x += step
                        }
                        var y = step
                        while (y < size.height) {
                            moveTo(0f, y)
                            lineTo(size.width, y)
                            y += step
                        }
                    }
                    val gridColor = ink.copy(alpha = 0.05f)
                    onDrawBehind {
                        drawPath(gridPath, gridColor, style = Stroke(width = strokeWidth))
                    }
                },
        ) {}

        // Brand mark in the empty top-right corner (T2: white bar, red presses).
        BrandMark(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 18.dp, end = 20.dp),
        )

        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(1.dp)),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${Build.MANUFACTURER} ${Build.MODEL}".uppercase(),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        letterSpacing = 2.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                // Shrink the dot wordmark to fit beside the version chip at
                // extreme display scaling instead of pushing it off-card.
                BoxWithConstraints {
                    val pitch = ((maxWidth - 70.dp) / dotTextUnits("REMAPPER"))
                        .coerceIn(3.5.dp, 7.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DotText(
                            "remapper".uppercase(),
                            color = MaterialTheme.colorScheme.onSurface,
                            pitchDp = pitch.value,
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(100))
                                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(100))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                "v$versionName",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                softWrap = false,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Essential Key + motion gestures",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(
                    label = "Essential Key",
                    on = accessibilityOn,
                    state = if (accessibilityOn) "Connected" else "Off",
                )
                StatusPill(
                    label = "Motion gestures",
                    on = gestureStatus == GestureStatus.LISTENING,
                    state = when (gestureStatus) {
                        GestureStatus.PAUSED -> "Paused"
                        GestureStatus.LISTENING -> "Listening"
                        GestureStatus.STARTING -> "Starting"
                        GestureStatus.OFF -> "Off"
                    },
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "SCAN",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(7.dp))
                    if (scanCode > 0) {
                        DotDigits(scanCode, MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        // No identity yet (non-Nothing device before Learn):
                        // blank glyphs at the same pitch instead of a fake code.
                        DotText("---", MaterialTheme.colorScheme.onSurfaceVariant, pitchDp = 3.4f)
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "LAST ACTION: ${latestEvent?.label ?: "none"}".uppercase(),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (latestEvent == null) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }

            if (recentTriggers.isNotEmpty()) {
                val use24Hour = AndroidDateFormat.is24HourFormat(context)
                val rows = tickerRows(recentTriggers) {
                    AppFormatters.tickerTime(it, Locale.getDefault(), use24Hour)
                }
                Column(
                    modifier = Modifier.animateContentSize(),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    rows.forEach { row ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                row.timeText,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                row.label.uppercase(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                letterSpacing = 0.8.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(
                                    alpha = row.alpha,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StatusPill(label: String, on: Boolean, state: String) {
    // Extreme-scaling protection only: weighted/ellipsized label + single-line
    // state. Unconditional weighting shifts the state word left even at stock
    // scaling (measured vs the pre-protection layout), so at stock the original
    // intrinsic label + weighted spacer (state flush right) is preserved exactly.
    val density = LocalDensity.current
    val protect = scalingProtectionActive(density.density, density.fontScale)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(100))
            .background(hairlineFill())
            .border(1.dp, hairlineBorder(), RoundedCornerShape(100))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(on)
        Spacer(Modifier.width(10.dp))
        // At extreme scaling the label yields (ellipsized, like the trigger
        // cards) instead of squeezing the status word into a mid-word wrap.
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = if (protect) 1 else Int.MAX_VALUE,
            overflow = if (protect) TextOverflow.Ellipsis else TextOverflow.Clip,
            modifier = if (protect) Modifier.weight(1f, fill = false) else Modifier,
        )
        Spacer(Modifier.weight(1f))
        Text(
            state.uppercase(),
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            maxLines = if (protect) 1 else Int.MAX_VALUE,
            softWrap = !protect,
            color = if (on) goodColor() else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

