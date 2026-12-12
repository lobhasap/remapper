package dev.lobha.remapper.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.app.NotificationCompat
import dev.lobha.remapper.Config
import dev.lobha.remapper.MainActivity

private const val TAG = "Remapper"
private const val CHANNEL_ID = "payments"
private const val NOTIFICATION_ID = 43

/**
 * Facade over the shared [AccessibilityGuardian]: takes the key service on and
 * off the enabled-accessibility-services list for users who granted
 * WRITE_SECURE_SETTINGS over ADB. Restoring after an update or reboot is one
 * use; pausing it while a payment app is open (those apps refuse payments
 * while any unrecognized accessibility service is enabled) is the other.
 * Every path refuses to resurrect a service the user switched off in
 * Settings themselves, unless Remapper was the one that paused it.
 *
 * All decisions and execution pairing live in the guardian module; this
 * object is the production wiring (real SecureSettings list store,
 * notifier, tile updater, watchdog scheduler) plus the historical entry
 * points callers already use.
 */
object AccessibilityKeeper {

    const val SERVICE =
        "dev.lobha.remapper/dev.lobha.remapper.service.KeyAccessibilityService"

    /**
     * Adds [service] to a colon-separated enabled-services list exactly once,
     * dropping empty entries. Pure, so it is tested on the JVM.
     */
    fun enabledServicesWith(existing: String?, service: String): String =
        addServiceEntry(existing, service)

    /** Removes [service] from the list, keeping every other service and the order. */
    fun enabledServicesWithout(existing: String?, service: String): String =
        removeServiceEntry(existing, service)

    /** Re-enables the service if the user opted in and the permission is granted. */
    fun restore(context: Context): Boolean = guardian(context).restore()

    /**
     * Takes the service off the list so payment apps stop flagging it, and
     * remembers that Remapper paused it (so [resume] may put it back). Posts an
     * ongoing notification with a Resume action while paused.
     */
    fun pause(context: Context): Boolean = guardian(context).pause()

    /**
     * Puts the service back after [pause]. Refuses when the user turned the
     * service off in Settings themselves (not paused by Remapper, guard off),
     * so a tile tap can never undo a deliberate Settings toggle.
     */
    fun resume(context: Context): Boolean = guardian(context).resume()

    /**
     * The one pause/resume choice both the tile and the in-app button share:
     * pause when enabled, resume when off, return whether it was handled
     * (false means the caller should fall back to Accessibility Settings).
     */
    fun toggle(context: Context): Boolean = guardian(context).toggle()

    /** Any path that brings the service back clears the paused state. */
    fun noteServiceEnabled(context: Context) {
        guardian(context).noteServiceEnabled()
    }

    /** Restarts watchdog + notification when a payment pause outlived the process. */
    fun reconcile(context: Context) {
        guardian(context).reconcilePausedState()
    }

    @Volatile
    private var guardianInstance: AccessibilityGuardian? = null

    /** The process-wide guardian, wired with the real adapters on first use. */
    internal fun guardian(context: Context): AccessibilityGuardian {
        guardianInstance?.let { return it }
        synchronized(this) {
            guardianInstance?.let { return it }
            val app = context.applicationContext
            val created = AccessibilityGuardian(
                listStore = SecureListStoreImpl(app),
                notifier = PaidNotifier(app),
                tileUpdater = PaidTileUpdater(app),
                watchdog = object : WatchdogScheduler {
                    override fun start() {
                        PaymentWatchdog.start(app)
                    }

                    override fun stop() {
                        PaymentWatchdog.stop()
                    }
                },
                foreground = { ForegroundPackage.current(app) },
                foregroundSince = { since -> ForegroundPackage.currentSince(app, since) },
                hasForegroundAccess = { ForegroundPackage.hasUsageAccess(app) },
                config = { Config(app) },
                ownPackage = { app.packageName },
                log = { Log.i(TAG, it) },
            )
            guardianInstance = created
            return created
        }
    }

    /** Production list store over Settings.Secure (own entry only). */
    private class SecureListStoreImpl(private val context: Context) : SecureListStore {

        override fun containsOwn(): Boolean = KeyAccessibilityService.isEnabled(context)

        override fun putOwn(present: Boolean): Boolean {
            val resolver = context.contentResolver
            val current = Settings.Secure.getString(
                resolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            )
            val updated = if (present) {
                addServiceEntry(current, SERVICE)
            } else {
                removeServiceEntry(current, SERVICE)
            }
            return try {
                Settings.Secure.putString(
                    resolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    updated,
                )
                if (present) {
                    Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
                }
                true
            } catch (_: SecurityException) {
                false
            }
        }
    }

    /** Production notifier: the ongoing paused-for-payments notification. */
    private class PaidNotifier(private val context: Context) : GuardianNotifier {

        override fun showPaused() {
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

        override fun cancel() {
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        }
    }

    /** Production tile updater. */
    private class PaidTileUpdater(private val context: Context) : GuardianTileUpdater {

        override fun refresh() {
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
}
