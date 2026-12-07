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

    override fun onCreate() {
        super.onCreate()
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
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val now = SystemClock.elapsedRealtime()
        when (event.sensor.type) {
            Sensor.TYPE_LINEAR_ACCELERATION -> chopDetector.onLinear(event.values, now)
            Sensor.TYPE_ACCELEROMETER -> {
                flipDetector.onRawAccel(event.values, now)
                if (linearAcceleration == null) chopDetector.onRawAccel(event.values, now)
            }

            Sensor.TYPE_GYROSCOPE -> twistDetector.onGyro(event.values, now)
        }
    }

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
        Events.lastTrigger.value = trigger.label
        if (config.haptics) Haptics.tick(this)
        ActionRunner.run(this, KeyAccessibilityService.instance, spec)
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
        private const val CHANNEL_ID = "gestures"
        private const val NOTIFICATION_ID = 42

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
