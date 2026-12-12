package dev.lobha.remapper.service

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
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
import dev.lobha.remapper.gesture.GestureRecognizer

/**
 * Foreground sensor listener for the Moto-style motion gestures. Runs separately from
 * the accessibility service so gestures work even if the key is left to Nothing OS.
 */
class GestureService : Service(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private lateinit var config: Config
    private lateinit var runtime: TriggerRuntime

    private var linearAcceleration: Sensor? = null

    /** null until the first battery read, so onCreate always applies the state. */
    private var batteryPaused: Boolean? = null
    private var receiverRegistered = false

    private val recognizer = GestureRecognizer()

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            BatteryStatus.invalidate()
            refreshBatteryGuard()
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        GestureRunState.setRunning(true)
        config = Config(this)
        runtime = TriggerRuntime.forGesture(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager

        createChannel()
        startForegroundInternal()
        registerBatteryReceiver()
        refreshBatteryGuard()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundInternal()
        refreshBatteryGuard()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        sensorManager.unregisterListener(this)
        if (receiverRegistered) {
            unregisterReceiver(batteryReceiver)
            receiverRegistered = false
        }
        instance = null
        Events.setGesturesPaused(false)
        GestureRunState.setRunning(false)
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (batteryPaused == true) return
        // The practice view owns detection while open; never fire actions here.
        if (Events.practiceActive.value) return
        // Sensor timestamps (not delivery time): correct under sensor batching.
        val now = event.timestamp / 1_000_000
        val trigger = when (event.sensor.type) {
            Sensor.TYPE_LINEAR_ACCELERATION ->
                recognizer.onLinearAcceleration(event.values, now)

            Sensor.TYPE_ACCELEROMETER ->
                recognizer.onAccelerometer(event.values, now, linearAcceleration != null)

            Sensor.TYPE_GYROSCOPE ->
                recognizer.onGyroscope(event.values, now)

            else -> null
        }
        if (trigger != null) fire(trigger)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun registerSensors() {
        sensorManager.unregisterListener(this)
        recognizer.chopSensitivity = config.chopSensitivity
        recognizer.twistSensitivity = config.twistSensitivity
        recognizer.reset()

        // Register only the sensors the currently-mapped gestures (or custom
        // sequences using them) can actually fire on. Anything mapped to
        // "Do nothing" and unused by a sequence costs no sensor power.
        val sequences = config.customSequences()
        fun needed(trigger: Trigger): Boolean =
            config.actionFor(trigger).type != ActionType.NONE ||
                sequences.any { trigger in it.steps }
        val chopNeeded = needed(Trigger.GESTURE_CHOP)
        val twistNeeded = needed(Trigger.GESTURE_TWIST)
        val flipNeeded = needed(Trigger.GESTURE_FLIP)

        linearAcceleration = if (chopNeeded) {
            sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
                ?.also { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        } else {
            null
        }

        val accelNeeded = flipNeeded || (chopNeeded && linearAcceleration == null)
        if (accelNeeded) {
            val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (accel != null) {
                val flipOnly = flipNeeded && !chopNeeded && !twistNeeded
                if (flipOnly) {
                    // Slow, batched accelerometer is plenty for a 500 ms hold.
                    sensorManager.registerListener(
                        this, accel, SensorManager.SENSOR_DELAY_NORMAL, 200_000,
                    )
                } else {
                    sensorManager.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
                }
            }
        }

        if (twistNeeded) {
            sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
                ?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
    }

    private fun registerBatteryReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            // Lock-state changes gate the sensors too: while locked with
            // "Ignore gestures" on, no sensor runs at all (the big saver).
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            batteryReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
    }

    /**
     * Re-evaluates whether sensors should run: battery policy, plus the lock
     * guard (sensors off entirely while locked when "Ignore gestures" is on).
     */
    private fun refreshBatteryGuard() {
        val settings = config.settings()
        val batteryPausedNow = BatteryPolicy.paused(
            settings,
            BatteryStatus.levelPercent(this),
            BatteryStatus.saverOn(this),
        )
        val lockedBlocked = settings.ignoreGesturesWhenLocked &&
            (getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true)
        val paused = batteryPausedNow || lockedBlocked
        if (paused == batteryPaused) return
        batteryPaused = paused
        if (paused) {
            sensorManager.unregisterListener(this)
        } else {
            registerSensors()
        }
        Events.setGesturesPaused(paused)
        startForegroundInternal()
    }

    private fun fire(trigger: Trigger) {
        runtime.fire(
            TriggerInput.GESTURE,
            trigger,
            gestureBatteryPaused = batteryPaused == true,
        )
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
        val paused = batteryPaused == true
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(dev.lobha.remapper.R.drawable.ic_stat_remapper)
            .setContentTitle(if (paused) "Motion gestures paused" else "Motion gestures on")
            .setContentText(
                if (paused) "Battery guard: not listening" else "Chop and twist are listening",
            )
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        private const val TAG = "Remapper"
        private const val CHANNEL_ID = "gestures"
        private const val NOTIFICATION_ID = 42

        @Volatile
        private var instance: GestureService? = null

        /** Lets the settings UI change sensitivity without restarting the listener. */
        fun updateSensitivity(chop: Float, twist: Float) {
            instance?.let {
                it.recognizer.chopSensitivity = chop
                it.recognizer.twistSensitivity = twist
            }
        }

        /** Re-evaluates the battery guard now (UI changed it while running). */
        fun refreshBatteryGuard() {
            instance?.refreshBatteryGuard()
        }

        /** Re-registers sensors after trigger mappings/sequences changed. */
        fun reregisterSensors() {
            instance?.registerSensors()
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
