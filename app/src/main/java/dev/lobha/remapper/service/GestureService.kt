package dev.lobha.remapper.service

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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.lobha.remapper.Config
import dev.lobha.remapper.MainActivity
import dev.lobha.remapper.Trigger

/**
 * Foreground sensor listener for the Moto-style motion gestures. Runs separately from
 * the accessibility service so gestures work even if the key is left to Nothing OS.
 */
class GestureService : Service() {

    private lateinit var config: Config
    private lateinit var runtime: TriggerRuntime
    private lateinit var feed: SensorFeed

    /**
     * The recognizer host is the feed's live sink; the fire tap is the
     * service's only addition (recognizer, sensitivities, proximity and
     * diagnostics live in the host).
     */
    private val host = RecognizerHost().apply { onTrigger = { fire(it) } }

    private lateinit var pauseController: GesturePauseController
    private var receiverRegistered = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            GuardSignalReader.invalidateBatteryCache()
            pauseController.refresh()
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        AppRuntime.instance.setGesturesRunning(true)
        config = Config(this)
        runtime = TriggerRuntime.forGesture(this) { KeyAccessibilityService.instance?.keyActions }
        feed = SensorFeeds.shared(this)
        pauseController = GesturePauseController(
            readSignals = { GuardSignalReader.read(this, config) },
            applyFeedPaused = { feed.setPrimaryPaused(it) },
            publishPaused = { AppRuntime.instance.setGesturesPaused(it) },
            onPausedChanged = { startForegroundInternal() },
        )

        createChannel()
        // Verdict first, claim second: sensors never register unpaused,
        // not even briefly at startup.
        pauseController.refresh()
        feed.claimPrimary(host, neededSensors(), paused = pauseController.isPaused)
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
        feed.releasePrimary(host)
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
    // "Do nothing" and unused by a sequence costs no sensor power. The
    // derivation itself is the pure sensorNeeds policy in SensorFeed.
    private fun neededSensors(): SensorNeeds = sensorNeeds(
        actionTypes = Trigger.motionTriggers().associateWith { config.actionFor(it).type },
        sequences = config.customSequences(),
    )

    private fun applySensorConfig() {
        val settings = config.settings()
        host.setSensitivities(settings.chopSensitivity, settings.twistSensitivity)
        host.reset()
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
            instance?.host?.setSensitivities(chop, twist)
        }

        /** Re-evaluates the pause verdict now (UI changed the guard while running). */
        fun refreshBatteryGuard() {
            instance?.pauseController?.refresh()
        }

        /** Re-registers sensors after trigger mappings/sequences changed. */
        fun reregisterSensors() {
            instance?.applySensors()
        }

        /** Guarded start: false (logged) instead of throwing when the platform refuses. */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, GestureService::class.java),
            )
            true
        } catch (t: Throwable) {
            Log.w(TAG, "gesture listener start refused", t)
            false
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, GestureService::class.java))
        }
    }
}
