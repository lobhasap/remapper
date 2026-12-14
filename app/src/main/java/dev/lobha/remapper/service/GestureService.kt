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
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Config
import dev.lobha.remapper.MainActivity
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.gesture.GestureRecognizer

/**
 * Foreground sensor listener for the Moto-style motion gestures. Runs separately from
 * the accessibility service so gestures work even if the key is left to Nothing OS.
 */
class GestureService : Service() {

    private lateinit var config: Config
    private lateinit var runtime: TriggerRuntime
    private lateinit var feed: SensorFeed

    /** Live sink: forwards samples to the recognizer and fires what it detects. */
    private val sink = object : SensorFeed.Sink {
        override fun onLinearAcceleration(values: FloatArray, nowMs: Long) {
            recognizer.onLinearAcceleration(values, nowMs)?.let { fire(it) }
        }

        override fun onAccelerometer(values: FloatArray, nowMs: Long, hasLinearSensor: Boolean) {
            recognizer.onAccelerometer(values, nowMs, hasLinearSensor)?.let { fire(it) }
        }

        override fun onGyroscope(values: FloatArray, nowMs: Long) {
            recognizer.onGyroscope(values, nowMs)?.let { fire(it) }
        }

        override fun onProximity(near: Boolean) {
            recognizer.setProximityNear(near)
        }
    }

    private lateinit var pauseController: GesturePauseController
    private var receiverRegistered = false

    private val recognizer = GestureRecognizer()

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            BatteryStatus.invalidate()
            pauseController.refresh()
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        AppRuntime.instance.setGesturesRunning(true)
        config = Config(this)
        runtime = TriggerRuntime.forGesture(this)
        feed = SensorFeeds.shared(this)
        pauseController = GesturePauseController(
            readSignals = {
                PauseSignals(
                    settings = config.settings(),
                    locked = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true,
                    levelPercent = BatteryStatus.levelPercent(this),
                    saverOn = BatteryStatus.saverOn(this),
                )
            },
            applyFeedPaused = { feed.setPrimaryPaused(it) },
            publishPaused = { AppRuntime.instance.setGesturesPaused(it) },
            onPausedChanged = { startForegroundInternal() },
        )

        createChannel()
        // Verdict first, claim second: sensors never register unpaused,
        // not even briefly at startup.
        pauseController.refresh()
        feed.claimPrimary(sink, neededSensors(), paused = pauseController.isPaused)
        applySensorConfig()

        startForegroundInternal()
        registerBatteryReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundInternal()
        pauseController.refresh()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        feed.releasePrimary(sink)
        if (receiverRegistered) {
            unregisterReceiver(batteryReceiver)
            receiverRegistered = false
        }
        instance = null
        pauseController.reset()
        AppRuntime.instance.setGesturesRunning(false)
        super.onDestroy()
    }

    // Register only the sensors the currently-mapped gestures (or custom
    // sequences using them) can actually fire on. Anything mapped to
    // "Do nothing" and unused by a sequence costs no sensor power.
    private fun neededSensors(): SensorNeeds {
        val sequences = config.customSequences()
        fun needed(trigger: Trigger): Boolean =
            config.actionFor(trigger).type != ActionType.NONE ||
                sequences.any { trigger in it.steps }
        return SensorNeeds(
            chop = needed(Trigger.GESTURE_CHOP),
            twist = needed(Trigger.GESTURE_TWIST),
            flip = needed(Trigger.GESTURE_FLIP),
        )
    }

    private fun applySensorConfig() {
        val settings = config.settings()
        recognizer.chopSensitivity = settings.chopSensitivity
        recognizer.twistSensitivity = settings.twistSensitivity
        recognizer.reset()
    }

    /** Re-applies sensitivities and the needed-sensor set after mappings changed. */
    private fun applySensors() {
        applySensorConfig()
        // The feed owns the pause invariant: while paused this refresh
        // registers nothing instead of draining sensors whose samples
        // would only be dropped.
        feed.refreshPrimary(neededSensors())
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

    private fun fire(trigger: Trigger) {
        runtime.fire(
            TriggerInput.GESTURE,
            trigger,
            gestureBatteryPaused = pauseController.isPaused,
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
        val paused = pauseController.isPaused
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(dev.lobha.remapper.R.drawable.ic_stat_remapper)
            .setContentTitle(if (paused) "Motion gestures paused" else "Motion gestures on")
            .setContentText(
                when (pauseController.pauseReason) {
                    PauseReason.BATTERY -> "Battery guard: not listening"
                    PauseReason.LOCK -> "Lock guard: not listening"
                    null -> "Chop and twist are listening"
                },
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

        /** Re-evaluates the pause verdict now (UI changed the guard while running). */
        fun refreshBatteryGuard() {
            instance?.pauseController?.refresh()
        }

        /** Re-registers sensors after trigger mappings/sequences changed. */
        fun reregisterSensors() {
            instance?.applySensors()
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
