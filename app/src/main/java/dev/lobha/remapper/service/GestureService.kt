package dev.lobha.remapper.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Config
import dev.lobha.remapper.Events
import dev.lobha.remapper.MainActivity
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.action.ActionRunner
import dev.lobha.remapper.action.Haptics
import dev.lobha.remapper.gesture.ChopDetector
import dev.lobha.remapper.gesture.FlipDetector
import dev.lobha.remapper.gesture.TwistDetector
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Foreground sensor listener for the Moto-style motion gestures. Runs separately from
 * the accessibility service so gestures work even if the key is left to Nothing OS.
 */
class GestureService : Service(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private lateinit var config: Config

    private var linearAcceleration: Sensor? = null

    private lateinit var chopDetector: ChopDetector
    private lateinit var twistDetector: TwistDetector
    private lateinit var flipDetector: FlipDetector

    /** Latest high-passed acceleration, shared so twist can reject a chop. */
    private var lastLinearMagnitude = 0f

    /** When the gyro last spun fast; used to stop a twist counting as a chop. */
    private var lastHighRotationAt = 0L

    /** One motion episode should fire one shortcut; the next needs a fresh gesture. */
    private var lastGestureAt = 0L

    override fun onCreate() {
        super.onCreate()
        running = true
        instance = this
        Events.gesturesRunning.value = true
        config = Config(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager

        chopDetector = ChopDetector { fire(Trigger.GESTURE_CHOP) }
        twistDetector = TwistDetector { fire(Trigger.GESTURE_TWIST) }
        flipDetector = FlipDetector { fire(Trigger.GESTURE_FLIP) }

        createChannel()
        startForegroundInternal()
        registerSensors()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundInternal()
        registerSensors()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        sensorManager.unregisterListener(this)
        running = false
        instance = null
        Events.gesturesRunning.value = false
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val now = SystemClock.elapsedRealtime()
        when (event.sensor.type) {
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                lastLinearMagnitude = magnitude(event.values)
                chopDetector.onLinear(event.values, now, recentlyRotating(now))
            }

            Sensor.TYPE_ACCELEROMETER -> {
                flipDetector.onRawAccel(event.values, now)
                if (linearAcceleration == null) {
                    lastLinearMagnitude =
                        chopDetector.onRawAccel(event.values, now, recentlyRotating(now))
                }
            }

            Sensor.TYPE_GYROSCOPE -> {
                // Only rotation around the phone's long axis means "twist"; pitch and
                // roll are how a chop moves, so they must not suppress chop detection.
                if (abs(event.values[1]) > ROTATION_GATE) lastHighRotationAt = now
                twistDetector.onGyro(event.values, now, lastLinearMagnitude)
            }
        }
    }

    private fun recentlyRotating(now: Long): Boolean =
        now - lastHighRotationAt < ROTATION_HOLD_MS

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun registerSensors() {
        sensorManager.unregisterListener(this)
        chopDetector.sensitivity = config.chopSensitivity
        twistDetector.sensitivity = config.twistSensitivity

        linearAcceleration = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
            ?.also { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }

        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }

        sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            ?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    private fun fire(trigger: Trigger) {
        val spec = config.actionFor(trigger)
        if (spec.type == ActionType.NONE) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastGestureAt < ARBITRATION_MS) return
        lastGestureAt = now
        Log.i(TAG, "gesture ${trigger.label} -> ${spec.type}")
        Events.lastTrigger.value = trigger.label
        Haptics.tick(this, config.hapticStrength)
        ActionRunner.run(this, KeyAccessibilityService.instance, spec)
        // The same wrist movement can look like both gestures; start the next one clean.
        chopDetector.reset()
        twistDetector.reset()
    }

    private fun startForegroundInternal() {
        val notification = buildNotification()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            },
        )
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Motion gestures",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps chop and twist gestures listening"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("Motion gestures on")
            .setContentText("Chop and twist are listening")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        private const val TAG = "Remapper"
        private const val CHANNEL_ID = "gestures"
        private const val NOTIFICATION_ID = 42
        private const val ARBITRATION_MS = 1000L
        private const val ROTATION_GATE = 4.0f
        private const val ROTATION_HOLD_MS = 220L

        @Volatile
        var running: Boolean = false
            private set

        @Volatile
        private var instance: GestureService? = null

        /** Lets the settings UI change sensitivity without restarting the listener. */
        fun updateSensitivity(chop: Float, twist: Float) {
            instance?.let {
                it.chopDetector.sensitivity = chop
                it.twistDetector.sensitivity = twist
            }
        }

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, GestureService::class.java),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, GestureService::class.java))
        }
    }
}

private fun magnitude(values: FloatArray): Float =
    sqrt(values[0] * values[0] + values[1] * values[1] + values[2] * values[2])
