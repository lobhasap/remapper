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
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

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

/** The app name rendered as a dot-matrix wordmark, like Nothing's own type. */
@Composable
internal fun DotWordmark() {
    val glyphs = mapOf(
        'R' to listOf("11110", "10001", "10001", "11110", "10100", "10010", "10001"),
        'E' to listOf("11111", "10000", "10000", "11110", "10000", "10000", "11111"),
        'M' to listOf("10001", "11011", "10101", "10101", "10001", "10001", "10001"),
        'A' to listOf("01110", "10001", "10001", "11111", "10001", "10001", "10001"),
        'P' to listOf("11110", "10001", "10001", "11110", "10000", "10000", "10000"),
    )
    val word = "REMAPPER"
    val pitch = 3.6.dp
    val color = MaterialTheme.colorScheme.onSurface
    Canvas(
        Modifier
            .size(width = pitch * (word.length * 6 - 1), height = pitch * 7)
            .semantics { contentDescription = "Remapper" },
    ) {
        val step = pitch.toPx()
        val r = 1.35.dp.toPx()
        word.forEachIndexed { letterIndex, ch ->
            val glyph = glyphs.getValue(ch)
            glyph.forEachIndexed { row, bits ->
                bits.forEachIndexed { col, bit ->
                    if (bit == '1') {
                        drawCircle(
                            color,
                            r,
                            Offset(((letterIndex * 6) + col) * step + step / 2, row * step + step / 2),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun HeroCard(
    accessibilityOn: Boolean,
    gesturesRunning: Boolean,
    gesturesPaused: Boolean,
    lastTrigger: String,
    recentTriggers: List<TriggerEvent> = emptyList(),
    scanCode: Int,
) {
    // The hero dot matrix brightens briefly whenever a trigger fires.
    val keyPulse = remember { Animatable(0f) }
    LaunchedEffect(lastTrigger) {
        if (lastTrigger.isNotBlank()) {
            keyPulse.snapTo(1f)
            keyPulse.animateTo(0f, tween(650))
        }
    }
    // One welcoming flash when the hero first appears.
    LaunchedEffect(Unit) {
        delay(350)
        keyPulse.snapTo(1f)
        keyPulse.animateTo(0f, tween(650))
    }
    val ink = MaterialTheme.colorScheme.onSurface

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    colors = if (isSystemInDarkTheme()) {
                        listOf(Color(0xFF1E1E1E), Color(0xFF0B0B0B))
                    } else {
                        listOf(Color.White, Color(0xFFE9E9E9))
                    },
                ),
            )
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f), RoundedCornerShape(24.dp)),
    ) {
        // Faint red aura behind the dot matrix, like a backlit Nothing glyph.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(220.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(
                                alpha = if (isSystemInDarkTheme()) 0.16f else 0.10f,
                            ),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        // Light mode only: a faint blueprint grid behind the hero content,
        // like graph paper on a technical drawing.
        if (!isSystemInDarkTheme()) {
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
        }
        // Nothing-style dot field in the corner. A faint grid sits underneath;
        // the pattern for the last fired trigger lights up dot by dot, then
        // settles. Idle shows a quiet four-dot mark.
        Canvas(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(width = 118.dp, height = 76.dp)
                .padding(top = 14.dp, end = 14.dp)
                .semantics {
                    contentDescription =
                        "Last trigger pattern: ${lastTrigger.ifBlank { "idle" }}"
                },
        ) {
            val gridAlpha = 0.13f + keyPulse.value * 0.10f
            val gap = 9.dp.toPx()
            var y = gap / 2
            while (y < size.height) {
                var x = gap / 2
                while (x < size.width) {
                    drawCircle(
                        color = ink.copy(alpha = gridAlpha),
                        radius = 1.5.dp.toPx(),
                        center = Offset(x, y),
                    )
                    x += gap
                }
                y += gap
            }

            val cx = size.width / 2f
            val cy = size.height / 2f
            var order = 0
            fun patternDot(dx: Float, dy: Float) {
                // Dots light up in order as the pulse decays, then settle dim.
                val wave = (1f - keyPulse.value) * 1.6f - order * 0.18f
                val alpha = 0.45f + 0.55f * wave.coerceIn(0f, 1f)
                drawCircle(
                    ink.copy(alpha = alpha),
                    radius = 2.6.dp.toPx(),
                    center = Offset(cx + dx, cy + dy),
                )
                order++
            }

            val identity = recentTriggers.firstOrNull()?.identity
            when (identity) {
                null -> {
                    patternDot(-5.dp.toPx(), -5.dp.toPx())
                    patternDot(5.dp.toPx(), -5.dp.toPx())
                    patternDot(-5.dp.toPx(), 5.dp.toPx())
                    patternDot(5.dp.toPx(), 5.dp.toPx())
                }

                TriggerIdentity.CameraShutter -> {
                    for ((dx, dy) in listOf(
                        9f to 0f, 6.4f to 6.4f, 0f to 9f, -6.4f to 6.4f,
                        -9f to 0f, -6.4f to -6.4f, 0f to -9f, 6.4f to -6.4f,
                    )) {
                        patternDot(dx.dp.toPx(), dy.dp.toPx())
                    }
                }

                is TriggerIdentity.Fired -> when (identity.trigger) {
                    Trigger.KEY_SINGLE -> patternDot(0f, 0f)

                    Trigger.KEY_DOUBLE -> {
                        patternDot(-7.dp.toPx(), 0f)
                        patternDot(7.dp.toPx(), 0f)
                    }

                    Trigger.KEY_TRIPLE -> {
                        patternDot(-9.dp.toPx(), 0f)
                        patternDot(0f, 0f)
                        patternDot(9.dp.toPx(), 0f)
                    }

                    Trigger.KEY_LONG -> {
                        patternDot(-7.dp.toPx(), 0f)
                        patternDot(0f, 0f)
                        patternDot(7.dp.toPx(), 0f)
                    }

                    Trigger.GESTURE_CHOP -> {
                        patternDot(-6.dp.toPx(), -6.dp.toPx())
                        patternDot(6.dp.toPx(), -6.dp.toPx())
                        patternDot(-6.dp.toPx(), 6.dp.toPx())
                        patternDot(6.dp.toPx(), 6.dp.toPx())
                    }

                    Trigger.GESTURE_TWIST -> {
                        for ((dx, dy) in listOf(
                            11f to 0f, 5.5f to 9.5f, -5.5f to 9.5f,
                            -11f to 0f, -5.5f to -9.5f, 5.5f to -9.5f,
                        )) {
                            patternDot(dx.dp.toPx(), dy.dp.toPx())
                        }
                    }

                    Trigger.GESTURE_FLIP -> {
                        patternDot(-8.dp.toPx(), 6.dp.toPx())
                        patternDot(0f, 6.dp.toPx())
                        patternDot(8.dp.toPx(), 6.dp.toPx())
                    }
                }
            }
        }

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
                DotWordmark()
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
                    state = when {
                        gesturesPaused -> "Paused"
                        gesturesRunning -> "Listening"
                        else -> "Off"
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
                    DotDigits(scanCode, MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "LAST · ${lastTrigger.ifBlank { "none" }}".uppercase(),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (lastTrigger.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }

            if (recentTriggers.isNotEmpty()) {
                val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                val alphas = listOf(0.85f, 0.5f, 0.32f)
                Column(
                    modifier = Modifier.animateContentSize(),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    recentTriggers.take(3).forEachIndexed { index, event ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                timeFormat.format(Date(event.at)),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                event.label.uppercase(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                letterSpacing = 0.8.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(
                                    alpha = alphas.getOrElse(index) { 0.32f },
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
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(100))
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

