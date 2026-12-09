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
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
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
import dev.lobha.remapper.gesture.GestureRecognizer

/**
 * Foreground sensor listener for the Moto-style motion gestures. Runs separately from
 * the accessibility service so gestures work even if the key is left to Nothing OS.
 */
class GestureService : Service(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private lateinit var config: Config
    private lateinit var dispatcher: TriggerDispatcher

    private var linearAcceleration: Sensor? = null

    /** null until the first battery read, so onCreate always applies the state. */
    private var batteryPaused: Boolean? = null
    private var receiverRegistered = false

    private val recognizer = GestureRecognizer()

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshBatteryGuard()
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    /**
     * While the key service is paused for a payment app, poll usage stats: once
     * a different app is in front, put the key service back. Cheap prefs reads
     * most ticks; the stats query only runs while paused and access is granted.
     */
    private val paymentWatcher = object : Runnable {
        override fun run() {
            try {
                checkPaymentResume()
            } catch (_: Exception) {
                // A failed tick just retries on the next one.
            }
            handler.postDelayed(this, PAYMENT_WATCH_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        Events.setGesturesRunning(true)
        config = Config(this)
        dispatcher = TriggerDispatcher(
            publish = { Events.publishTrigger(it) },
            tickHaptics = { Haptics.tick(this, it) },
            runAction = { spec ->
                ActionRunner.run(this, KeyAccessibilityService.instance, spec)
            },
            tapShutter = { false },
            log = { Log.i(TAG, it) },
        )
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager

        createChannel()
        startForegroundInternal()
        registerBatteryReceiver()
        refreshBatteryGuard()
        handler.postDelayed(paymentWatcher, PAYMENT_WATCH_INTERVAL_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundInternal()
        refreshBatteryGuard()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacks(paymentWatcher)
        sensorManager.unregisterListener(this)
        if (receiverRegistered) {
            unregisterReceiver(batteryReceiver)
            receiverRegistered = false
        }
        instance = null
        Events.setGesturesPaused(false)
        Events.setGesturesRunning(false)
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (batteryPaused == true) return
        val now = SystemClock.elapsedRealtime()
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

        linearAcceleration = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
            ?.also { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }

        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }

        sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            ?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    private fun registerBatteryReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        ContextCompat.registerReceiver(
            this,
            batteryReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
    }

    /** Reads the battery and stops or resumes the sensors to match the policy. */
    private fun refreshBatteryGuard() {
        val paused = BatteryPolicy.paused(
            config.settings(),
            BatteryStatus.levelPercent(this),
            BatteryStatus.saverOn(this),
        )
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

    /** Puts the key service back once the user has left the payment app. */
    private fun checkPaymentResume() {
        if (!config.pausedForPayment) return
        val since = config.pausedForPaymentAt
        val foreground = if (since > 0L) {
            ForegroundPackage.currentSince(this, since)
        } else {
            ForegroundPackage.current(this)
        }
        if (PaymentGuard.shouldResume(config.settings(), foreground, packageName)) {
            Log.i(TAG, "payment app left ($foreground); resuming key service")
            AccessibilityKeeper.resume(this)
        }
    }

    private fun fire(trigger: Trigger) {
        dispatcher.dispatch(
            input = TriggerInput.GESTURE,
            trigger = trigger,
            settings = config.settings(),
            spec = config.actionFor(trigger),
            locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked,
            levelPercent = BatteryStatus.levelPercent(this),
            saverOn = BatteryStatus.saverOn(this),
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
            .setSmallIcon(android.R.drawable.ic_menu_compass)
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
        private const val PAYMENT_WATCH_INTERVAL_MS = 5_000L

        @Volatile
        private var instance: GestureService? = null

        /** Lets the settings UI change sensitivity without restarting the listener. */
        fun updateSensitivity(chop: Float, twist: Float) {
            instance?.let {
                it.recognizer.chopSensitivity = chop
                it.recognizer.twistSensitivity = twist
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
