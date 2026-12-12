package dev.lobha.remapper.ui

import android.app.Activity
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.Events
import dev.lobha.remapper.TriggerIdentity
import dev.lobha.remapper.service.BackMatrixDisplay
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.gesture.GestureRecognizer
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * One practice session: a private [GestureRecognizer] instance fed sensor
 * samples by the practice screen, counting detections. Nothing fires — this
 * is the recognizer with the user's sensitivities and no service attached.
 */
internal class GesturePracticeSession(
    chopSensitivity: Float,
    twistSensitivity: Float,
    private val recognizer: GestureRecognizer = GestureRecognizer(),
) {

    init {
        recognizer.chopSensitivity = chopSensitivity
        recognizer.twistSensitivity = twistSensitivity
    }

    var lastDetected: Trigger? = null
        private set

    private val mutableCounts = mutableMapOf<Trigger, Int>()

    val counts: Map<Trigger, Int> get() = mutableCounts

    fun count(trigger: Trigger): Int = mutableCounts[trigger] ?: 0

    fun onLinearAcceleration(values: FloatArray, now: Long): Trigger? =
        record(recognizer.onLinearAcceleration(values, now))

    fun onAccelerometer(values: FloatArray, now: Long, hasLinearSensor: Boolean): Trigger? =
        record(recognizer.onAccelerometer(values, now, hasLinearSensor))

    fun onGyroscope(values: FloatArray, now: Long): Trigger? =
        record(recognizer.onGyroscope(values, now))

    private fun record(trigger: Trigger?): Trigger? {
        if (trigger != null) {
            lastDetected = trigger
            mutableCounts[trigger] = count(trigger) + 1
        }
        return trigger
    }
}

private fun magnitude(values: FloatArray): Float =
    sqrt(values[0] * values[0] + values[1] * values[1] + values[2] * values[2])

private fun shortLabel(trigger: Trigger): String = when (trigger) {
    Trigger.GESTURE_CHOP -> "CHOP"
    Trigger.GESTURE_TWIST -> "TWIST"
    Trigger.GESTURE_FLIP -> "FLIP"
    else -> trigger.label.uppercase()
}

/**
 * Full-screen gesture practice: registers the motion sensors while visible,
 * feeds its own recognizer, and shows what each detected gesture triggers.
 * The gesture service is untouched and no action ever fires here.
 */
@Composable
internal fun GesturePracticeScreen(
    chopSensitivity: Float,
    twistSensitivity: Float,
    actions: Map<Trigger, ActionSpec>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val session = remember {
        GesturePracticeSession(
            chopSensitivity = chopSensitivity,
            twistSensitivity = twistSensitivity,
        )
    }
    var detected by remember { mutableStateOf<Trigger?>(null) }
    var counts by remember { mutableStateOf<Map<Trigger, Int>>(emptyMap()) }
    var linearMag by remember { mutableFloatStateOf(0f) }
    var twistMag by remember { mutableFloatStateOf(0f) }
    val lastMeterAt = remember { mutableLongStateOf(0L) }
    val hapticNow by rememberUpdatedState(haptic)

    BackHandler { onClose() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(session, lifecycleOwner) {
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val hasLinear = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) != null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val now = event.timestamp / 1_000_000
                val meterDue = now - lastMeterAt.longValue >= 50
                val hit = when (event.sensor.type) {
                    Sensor.TYPE_LINEAR_ACCELERATION -> {
                        if (meterDue) {
                            lastMeterAt.longValue = now
                            linearMag = magnitude(event.values)
                        }
                        session.onLinearAcceleration(event.values, now)
                    }

                    Sensor.TYPE_ACCELEROMETER -> {
                        if (!hasLinear && meterDue) {
                            lastMeterAt.longValue = now
                            linearMag = (magnitude(event.values) - 9.8f).coerceAtLeast(0f)
                        }
                        session.onAccelerometer(event.values, now, hasLinear)
                    }

                    Sensor.TYPE_GYROSCOPE -> {
                        if (meterDue) {
                            lastMeterAt.longValue = now
                            twistMag = abs(event.values[1])
                        }
                        session.onGyroscope(event.values, now)
                    }

                    else -> null
                }
                if (hit != null) {
                    detected = hit
                    counts = session.counts.toMap()
                    hapticNow.performHapticFeedback(HapticFeedbackType.LongPress)
                    // Rear flash mirrors a real fire (same gates: toggle,
                    // battery, schedule) — practice still fires no action.
                    BackMatrixDisplay.onTrigger(context, TriggerIdentity.Fired(hit))
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        val window = (context as? Activity)?.window

        // Sensors + suppression flag live only while the activity is visible:
        // ON_PAUSE/ON_STOP stops both (real gestures work again, no background
        // sensor drain); ON_START/ON_RESUME re-arms practice when returning.
        var listening = false
        fun startListening() {
            if (listening) return
            listening = true
            Events.setPracticeActive(true)
            sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
                ?.also { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
            sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                ?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
            sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
                ?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        fun stopListening() {
            if (!listening) return
            listening = false
            Events.setPracticeActive(false)
            sensorManager.unregisterListener(listener)
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> startListening()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> stopListening()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopListening()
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
                Text("‹ Done", fontSize = 15.sp, fontWeight = FontWeight.Medium)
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
            valueText = "%.0f m/s²".format(linearMag),
            fraction = linearMag / 25f,
        )
        Spacer(Modifier.height(14.dp))
        PracticeMeter(
            label = "Twist strength",
            valueText = "%.1f rad/s".format(twistMag),
            fraction = twistMag / 15f,
        )

        Spacer(Modifier.height(24.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Trigger.motionTriggers().forEach { trigger ->
                val n = counts[trigger] ?: 0
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TriggerGlyph(
                        trigger,
                        if (n > 0) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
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
                        TriggerGlyph(t, MaterialTheme.colorScheme.onSurfaceVariant)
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
                Box(
                    modifier = Modifier.size(84.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier.graphicsLayer {
                            scaleX = 3f
                            scaleY = 3f
                        },
                    ) {
                        TriggerGlyph(trigger, MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.height(10.dp))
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
