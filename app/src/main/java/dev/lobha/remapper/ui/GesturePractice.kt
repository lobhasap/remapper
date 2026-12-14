package dev.lobha.remapper.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.AppFormatters
import dev.lobha.remapper.TriggerIdentity
import dev.lobha.remapper.service.BackMatrixDisplay
import dev.lobha.remapper.service.RecognizerHost
import dev.lobha.remapper.service.SensorFeeds
import dev.lobha.remapper.service.REAR_MATRIX_SIZE
import dev.lobha.remapper.service.RearAnimations
import dev.lobha.remapper.service.RearPanelPlayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.lobha.remapper.Trigger
import kotlinx.coroutines.delay


private fun shortLabel(trigger: Trigger): String = when (trigger) {
    Trigger.GESTURE_CHOP -> "CHOP"
    Trigger.GESTURE_TWIST -> "TWIST"
    Trigger.GESTURE_FLIP -> "FLIP"
    else -> trigger.label.uppercase()
}

/**
 * Full-screen gesture practice: a [PracticeSession] claims the shared
 * recognizer host as the feed's override while visible, and shows what
 * each detected gesture triggers. The gesture service is untouched and
 * no action ever fires here.
 */
@Composable
internal fun GesturePracticeScreen(
    chopSensitivity: Float,
    twistSensitivity: Float,
    actions: Map<Trigger, ActionSpec>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    hasGyroscope: Boolean = true,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    // The practice session owns counters/meters/claim lifecycle over the
    // shared recognizer host; this screen only renders its flows.
    val session = remember {
        PracticeSession(
            host = RecognizerHost().apply { setSensitivities(chopSensitivity, twistSensitivity) },
            feed = SensorFeeds.shared(context),
            onRearFlash = { hit -> BackMatrixDisplay.onTrigger(context, TriggerIdentity.Fired(hit)) },
            onHaptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
            keepScreenOn = { on ->
                val window = (context as? Activity)?.window
                if (on) {
                    window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            },
        )
    }
    val detected by session.detected.collectAsStateWithLifecycle()
    val counts by session.counts.collectAsStateWithLifecycle()
    val linearMag by session.linearMag.collectAsStateWithLifecycle()
    val twistMag by session.twistMag.collectAsStateWithLifecycle()
    val twistSummary by session.twistSummary.collectAsStateWithLifecycle()

    BackHandler { onClose() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(session, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> session.start()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> session.stop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            session.stop()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) {
                Text(
                    "${AppFormatters.backChevron(LocalLayoutDirection.current == LayoutDirection.Rtl)} Done",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Text(
            "PRACTICE GESTURES",
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            "Learn your gestures",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            "Nothing fires — just practice. Make a gesture and see what it triggers.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )

        Spacer(Modifier.height(24.dp))
        PracticeResultCard(trigger = detected, actions = actions)

        Spacer(Modifier.height(24.dp))
        PracticeMeter(
            label = "Chop strength",
            valueText = "${AppFormatters.measurement(linearMag, 0)} m/s²",
            fraction = linearMag / 25f,
        )
        Spacer(Modifier.height(14.dp))
        PracticeMeter(
            label = "Twist strength",
            valueText = "${AppFormatters.measurement(twistMag, 1)} rad/s",
            fraction = twistMag / 15f,
        )
        twistSummary?.let { summary ->
            Text(
                summary,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (!hasGyroscope) {
            // Without a gyroscope the twist meter can never move; say so
            // instead of leaving a mysteriously dead instrument on screen.
            Text(
                "Twist needs a gyroscope — this phone doesn't have one, so twist " +
                    "can't fire and its meter stays at zero. Chop and flip still work.",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        Spacer(Modifier.height(24.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Trigger.motionTriggers().forEach { trigger ->
                val n = counts[trigger] ?: 0
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    RearAnimationPreview(
                        trigger,
                        size = 54.dp,
                        alphaScale = if (n > 0) 1f else 0.3f,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "×$n",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        shortLabel(trigger),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            "Practice uses your current sensitivity sliders. If a gesture won't register, close this and lower its slider a little.",
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PracticeResultCard(
    trigger: Trigger?,
    actions: Map<Trigger, ActionSpec>,
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (trigger == null) MaterialTheme.colorScheme.surface
                else MaterialTheme.colorScheme.primaryContainer,
                shape,
            )
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (trigger == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Trigger.motionTriggers().forEach { t ->
                        RearAnimationPreview(t, size = 72.dp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Make a gesture…", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Chop twice, twist your wrist, or flip the phone face-down.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else {
                RearAnimationPreview(trigger, size = 136.dp)
                Spacer(Modifier.height(14.dp))
                Text(
                    shortLabel(trigger),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "TRIGGERS",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    letterSpacing = 1.5.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    (actions[trigger] ?: ActionSpec()).display,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun PracticeMeter(label: String, valueText: String, fraction: Float) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(
                valueText,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(5.dp)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(10.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(5.dp)),
            )
        }
    }
}

/**
 * On-screen preview of a trigger's rear-panel animation: the same locked
 * frames the panel plays ([RearAnimations.framesFor]), looped at the panel's
 * frame rate on a black matrix panel. Practice shows these instead of the
 * static trigger icons, so what is previewed here is what flashes on the back.
 */
@Composable
private fun RearAnimationPreview(
    trigger: Trigger,
    size: Dp,
    alphaScale: Float = 1f,
) {
    val frames = remember(trigger) { RearAnimations.framesFor(trigger) }
    var frameIndex by remember(trigger) { mutableIntStateOf(0) }
    LaunchedEffect(trigger) {
        while (true) {
            delay(RearPanelPlayer.FRAME_MS)
            frameIndex = (frameIndex + 1) % frames.size
        }
    }
    val frame = frames.getOrElse(frameIndex % frames.size) { emptyList() }
    Box(
        modifier = Modifier
            .size(size)
            .background(Color.Black, RoundedCornerShape(size * 0.18f))
            .semantics { contentDescription = "${trigger.label} rear panel animation" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(size * 0.08f)) {
            val cell = this.size.minDimension / REAR_MATRIX_SIZE
            for (c in frame) {
                drawCircle(
                    color = Color.White.copy(
                        alpha = (c.intensity * alphaScale).coerceIn(0f, 1f),
                    ),
                    radius = cell * 0.38f,
                    center = Offset((c.x + 0.5f) * cell, (c.y + 0.5f) * cell),
                )
            }
        }
    }
}
