package dev.lobha.remapper.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ripple
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.lobha.remapper.ActionParams
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Config
import dev.lobha.remapper.Events
import dev.lobha.remapper.TriggerEvent
import dev.lobha.remapper.TriggerIdentity
import dev.lobha.remapper.Picker
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.service.AccessibilityKeeper
import dev.lobha.remapper.service.BatteryPolicy
import dev.lobha.remapper.service.ForegroundPackage
import dev.lobha.remapper.service.KeyAccessibilityService
import dev.lobha.remapper.service.PaymentAppDetector
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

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
    val patterns = mapOf(
        '0' to listOf("111", "101", "101", "101", "111"),
        '1' to listOf("010", "110", "010", "010", "111"),
        '2' to listOf("111", "001", "111", "100", "111"),
        '3' to listOf("111", "001", "111", "001", "111"),
        '4' to listOf("101", "101", "111", "001", "001"),
        '5' to listOf("111", "100", "111", "001", "111"),
        '6' to listOf("111", "100", "111", "101", "111"),
        '7' to listOf("111", "001", "001", "010", "010"),
        '8' to listOf("111", "101", "111", "101", "111"),
        '9' to listOf("111", "101", "111", "001", "111"),
    )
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
            val pattern = patterns[ch] ?: patterns.getValue('0')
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

/** Matrix display grid size (columns x rows) for [dotPatternFor]. */
internal const val MATRIX_COLS = 7
internal const val MATRIX_ROWS = 5

/**
 * Lit cells (column, row) for the hero matrix display. Only Essential Key
 * presses and motion gestures have patterns; camera shutter and no event
 * light nothing.
 */
internal fun dotPatternFor(identity: TriggerIdentity?): List<Pair<Int, Int>> {
    val fired = identity as? TriggerIdentity.Fired ?: return emptyList()
    return when (fired.trigger) {
        Trigger.KEY_SINGLE -> listOf(3 to 2)
        Trigger.KEY_DOUBLE -> listOf(2 to 2, 4 to 2)
        Trigger.KEY_TRIPLE -> listOf(1 to 2, 3 to 2, 5 to 2)
        Trigger.KEY_LONG -> listOf(1 to 2, 2 to 2, 3 to 2, 4 to 2, 5 to 2)
        Trigger.GESTURE_CHOP -> listOf(5 to 0, 4 to 1, 3 to 2, 2 to 3, 1 to 4)
        Trigger.GESTURE_TWIST -> listOf(2 to 1, 3 to 1, 4 to 1, 2 to 2, 4 to 2, 2 to 3, 3 to 3, 4 to 3)
        Trigger.GESTURE_FLIP -> listOf(3 to 0, 3 to 1, 3 to 2, 3 to 3, 2 to 4, 3 to 4, 4 to 4)
    }
}

/** The hero matrix display: a dim dot grid with the last trigger's pattern lit. */
@Composable
internal fun MatrixDisplay(latestEvent: TriggerEvent?) {
    val lit = dotPatternFor(latestEvent?.identity)
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(latestEvent?.at) {
        if (lit.isNotEmpty()) {
            pulse.snapTo(1f)
            pulse.animateTo(0f, tween(650))
        }
    }
    val litColor = MaterialTheme.colorScheme.onSurface
    val dimColor = litColor.copy(alpha = 0.10f)
    val pitch = 10.dp
    Canvas(
        Modifier
            .size(width = pitch * MATRIX_COLS, height = pitch * MATRIX_ROWS)
            .semantics {
                contentDescription = if (lit.isEmpty()) {
                    "Matrix display"
                } else {
                    "Matrix display: ${latestEvent?.label}"
                }
            },
    ) {
        val stepX = size.width / MATRIX_COLS
        val stepY = size.height / MATRIX_ROWS
        val litSet = lit.toSet()
        for (row in 0 until MATRIX_ROWS) {
            for (col in 0 until MATRIX_COLS) {
                val center = Offset(col * stepX + stepX / 2, row * stepY + stepY / 2)
                if ((col to row) in litSet) {
                    drawCircle(litColor, stepX * 0.34f * (1f + pulse.value * 0.35f), center)
                } else {
                    drawCircle(dimColor, stepX * 0.16f, center)
                }
            }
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
    gesturesRunning: Boolean,
    gesturesPaused: Boolean,
    gesturesEnabled: Boolean,
    latestEvent: TriggerEvent?,
    recentTriggers: List<TriggerEvent> = emptyList(),
    scanCode: Int,
    matrixDisplay: Boolean,
) {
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
        // paper on a technical drawing (both themes).
        Canvas(Modifier.matchParentSize()) {
            val step = 26.dp.toPx()
            val gridColor = ink.copy(alpha = 0.05f)
            var x = step
            while (x < size.width) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                x += step
            }
            var y = step
            while (y < size.height) {
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                y += step
            }
        }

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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DotText(
                        "remapper".uppercase(),
                        color = MaterialTheme.colorScheme.onSurface,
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
                            color = MaterialTheme.colorScheme.primary,
                        )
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
                    on = gesturesRunning && !gesturesPaused,
                    state = when (gestureStatus(gesturesRunning, gesturesPaused, gesturesEnabled)) {
                        GestureStatus.PAUSED -> "Paused"
                        GestureStatus.LISTENING -> "Listening"
                        GestureStatus.STARTING -> "Starting"
                        GestureStatus.OFF -> "Off"
                    },
                )
            }

            if (matrixDisplay) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "MATRIX",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    MatrixDisplay(latestEvent)
                }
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
                    DotDigits(scanCode, MaterialTheme.colorScheme.onSurfaceVariant)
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
                val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                val rows = tickerRows(recentTriggers) { timeFormat.format(Date(it)) }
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
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        Text(
            state.uppercase(),
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = if (on) goodColor() else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

