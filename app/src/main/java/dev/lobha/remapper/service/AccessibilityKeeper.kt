package dev.lobha.remapper.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import dev.lobha.remapper.Config
import dev.lobha.remapper.MainActivity

/**
 * Takes the key service on and off the enabled-accessibility-services list for
 * users who granted WRITE_SECURE_SETTINGS over ADB. Restoring after an update
 * or reboot is one use; pausing it while a payment app is open (those apps
 * refuse payments while any unrecognized accessibility service is enabled) is
 * the other. Every path refuses to resurrect a service the user switched off
 * in Settings themselves, unless Remapper was the one that paused it.
 */
object AccessibilityKeeper {

    const val SERVICE =
        "dev.lobha.remapper/dev.lobha.remapper.service.KeyAccessibilityService"

    private const val CHANNEL_ID = "payments"
    private const val NOTIFICATION_ID = 43

    /**
     * Adds [service] to a colon-separated enabled-services list exactly once,
     * dropping empty entries. Pure, so it is tested on the JVM.
     */
    fun enabledServicesWith(existing: String?, service: String): String {
        val current = existing.orEmpty().split(':').filter { it.isNotBlank() }
        if (service in current) return current.joinToString(":")
        return (current + service).joinToString(":")
    }

    /** Removes [service] from the list, keeping every other service and the order. */
    fun enabledServicesWithout(existing: String?, service: String): String =
        existing.orEmpty().split(':')
            .filter { it.isNotBlank() && it != service }
            .joinToString(":")

    /** Re-enables the service if the user opted in and the permission is granted. */
    fun restore(context: Context): Boolean {
        val config = Config(context)
        if (!AccessibilityLifecycle.shouldAct(LifecycleIntent.RESTORE, snapshot(context, config))) {
            return false
        }
        return writeServices(context) { enabledServicesWith(it, SERVICE) }
    }

    /**
     * Takes the service off the list so payment apps stop flagging it, and
     * remembers that Remapper paused it (so [resume] may put it back). Posts an
     * ongoing notification with a Resume action while paused.
     */
    fun pause(context: Context): Boolean {
        val config = Config(context)
        if (!AccessibilityLifecycle.shouldAct(LifecycleIntent.PAUSE, snapshot(context, config))) {
            return false
        }
        val resolver = context.contentResolver
        val current = Settings.Secure.getString(
            resolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
        return try {
            Settings.Secure.putString(
                resolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                enabledServicesWithout(current, SERVICE),
            )
            config.pausedForPayment = true
            config.pausedForPaymentAt = System.currentTimeMillis()
            notifyPaused(context)
            requestTileUpdate(context)
            PaymentWatchdog.start(context)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * Puts the service back after [pause]. Refuses when the user turned the
     * service off in Settings themselves (not paused by Remapper, guard off),
     * so a tile tap can never undo a deliberate Settings toggle.
     */
    fun resume(context: Context): Boolean {
        val config = Config(context)
        val snap = snapshot(context, config)
        if (snap.serviceEnabled) {
            noteServiceEnabled(context)
            return false
        }
        if (!AccessibilityLifecycle.shouldAct(LifecycleIntent.RESUME, snap)) return false
        if (!writeServices(context) { enabledServicesWith(it, SERVICE) }) return false
        noteServiceEnabled(context)
        requestTileUpdate(context)
        return true
    }

    /**
     * The one pause/resume choice both the tile and the in-app button share:
     * pause when enabled, resume when off, return whether it was handled
     * (false means the caller should fall back to Accessibility Settings).
     */
    fun toggle(context: Context): Boolean =
        if (KeyAccessibilityService.isEnabled(context)) pause(context) else resume(context)

    /** Any path that brings the service back clears the paused state. */
    fun noteServiceEnabled(context: Context) {
        PaymentWatchdog.stop()
        val config = Config(context)
        config.pausedForPayment = false
        config.pausedForPaymentAt = 0L
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    private fun snapshot(context: Context, config: Config): LifecycleSnapshot =
        LifecycleSnapshot(
            serviceEnabled = KeyAccessibilityService.isEnabled(context),
            pausedForPayment = config.pausedForPayment,
            paymentGuard = config.paymentGuard,
            keepAccessibility = config.keepAccessibility,
        )

    private fun writeServices(context: Context, transform: (String?) -> String): Boolean {
        val resolver = context.contentResolver
        val current = Settings.Secure.getString(
            resolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
        return try {
            Settings.Secure.putString(
                resolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                transform(current),
            )
            Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun notifyPaused(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Payments",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Shown while the Essential Key service is paused for a payment app"
                setShowBadge(false)
            },
        )
        val resume = PendingIntent.getBroadcast(
            context,
            7,
            Intent(context, PaymentResumeReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val open = PendingIntent.getActivity(
            context,
            8,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(dev.lobha.remapper.R.drawable.ic_stat_remapper)
            .setContentTitle("Essential Key paused for payments")
            .setContentText("Banking apps block accessibility services. Resume Remapper when you're done.")
            .setContentIntent(open)
            .addAction(0, "Resume key", resume)
            .setOngoing(true)
            .setSilent(true)
            .build()
        try {
            manager.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted: the tile and in-app button still work.
        }
    }

    private fun requestTileUpdate(context: Context) {
        try {
            TileService.requestListeningState(
                context,
                ComponentName(context, PaymentTileService::class.java),
            )
        } catch (_: Exception) {
            // Tile not added yet, or the system refused: harmless.
        }
    }
}
