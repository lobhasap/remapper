package dev.lobha.remapper.action

import android.Manifest
import android.app.NotificationChannel
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.app.NotificationManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.lobha.remapper.service.BoundKeyResolver
import dev.lobha.remapper.service.BoundKeyResolvers
import dev.lobha.remapper.service.LaunchPresentation
import dev.lobha.remapper.service.NotificationIds
import dev.lobha.remapper.service.launchPresentation

/**
 * The seam between the action dispatch table and the Android system edges it
 * drives: torch, camera intent, media keys, ringer, app launching and toasts.
 * The production adapter is [AndroidSystemActionPort]; tests use a fake, so
 * every action — not just the KeyActions-routed ones — is JVM-testable
 * through the one interface.
 */
interface SystemActionPort {

    fun toast(message: String)

    fun hasFlash(): Boolean

    fun isTorchOn(): Boolean

    fun setTorch(on: Boolean)

    /**
     * Opens the camera app; [locked] (from the dispatch snapshot, not a
     * fresh read) selects the secure variant that works from the lock
     * screen.
     */
    fun openCamera(locked: Boolean)

    fun dispatchMediaKey(keyCode: Int)

    fun ringerMode(): Int

    fun setRingerMode(mode: Int)

    fun canSilent(): Boolean

    fun hasLaunchIntent(packageName: String): Boolean

    fun startApp(packageName: String)
}

/** [SystemActionPort] over the real Android system services (singleton). */
class AndroidSystemActionPort private constructor(
    private val context: Context,
    private val boundKey: BoundKeyResolver,
) : SystemActionPort {

    @Volatile
    private var torchOn = false

    @Volatile
    private var torchCallbackRegistered = false

    @Volatile
    private var flashCameraId: String? = null

    init {
        // Register at creation (not on first toggle) so the callback's initial
        // state delivery syncs torchOn before the first toggle ever runs.
        runCatching { registerTorchCallback(cameraManager()) }
    }

    override fun toast(message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    override fun hasFlash(): Boolean = flashId() != null

    override fun isTorchOn(): Boolean = torchOn

    override fun setTorch(on: Boolean) {
        val manager = cameraManager()
        registerTorchCallback(manager)
        val id = flashId() ?: throw IllegalStateException("no flash")
        manager.setTorchMode(id, on)
    }

    override fun openCamera(locked: Boolean) {
        // While locked, the secure variant opens the camera without first
        // demanding an unlock; unlocked keeps the normal camera intent.
        // [locked] comes from the dispatch snapshot (one read per event).
        val intent = Intent(if (locked) STILL_IMAGE_CAMERA_SECURE else STILL_IMAGE_CAMERA)
        launchOrNotify(intent, "Camera")
    }

    override fun dispatchMediaKey(keyCode: Int) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(
            android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, keyCode),
        )
        audio.dispatchMediaKeyEvent(
            android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, keyCode),
        )
    }

    override fun ringerMode(): Int =
        (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).ringerMode

    override fun setRingerMode(mode: Int) {
        (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).ringerMode = mode
    }

    override fun canSilent(): Boolean =
        context.getSystemService(NotificationManager::class.java)
            .isNotificationPolicyAccessGranted

    override fun hasLaunchIntent(packageName: String): Boolean =
        context.packageManager.getLaunchIntentForPackage(packageName) != null

    override fun startApp(packageName: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: throw IllegalStateException("no launch intent for $packageName")
        val label = try {
            context.packageManager.getApplicationLabel(
                context.packageManager.getApplicationInfo(packageName, 0),
            ).toString()
        } catch (_: Exception) {
            packageName
        }
        launchOrNotify(intent, label)
    }

    /**
     * Launches [intent] directly while the accessibility service is bound.
     * Without it (service off, or paused for a payment), Android blocks
     * background activity launches from the gesture service — verified on
     * device — so surface a tappable heads-up notification instead of
     * silently dropping the launch.
     */
    private fun launchOrNotify(intent: Intent, title: String) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        when (
            launchPresentation(
                boundKeyAvailable = boundKey.keyActionsAvailable(),
                notificationsPermitted = notificationsPermitted(),
            )
        ) {
            LaunchPresentation.DIRECT -> {
                // "Bound = allowed" is verified on the Nothing phone at
                // targetSdk 34, but a stricter platform/OEM refusal must
                // degrade to the notification fallback, not vanish.
                try {
                    context.startActivity(intent)
                } catch (t: Throwable) {
                    Log.w(TAG, "direct launch refused for $title; falling back", t)
                    if (notificationsPermitted()) {
                        notifyLaunch(intent, title)
                    } else {
                        toast("Couldn't open $title — notifications are off")
                    }
                }
            }

            LaunchPresentation.NOTIFIED -> notifyLaunch(intent, title)

            // Android 13+ without the permission would silently drop the
            // notification (and the launch with it) — degrade visibly.
            LaunchPresentation.SUPPRESSED ->
                toast("Couldn't open $title — notifications are off")
        }
    }

    private fun notificationsPermitted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun notifyLaunch(intent: Intent, title: String) {
        ensureLaunchesChannel()
        val manager = context.getSystemService(NotificationManager::class.java)
        val pending = PendingIntent.getActivity(
            context,
            title.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, NotificationIds.LAUNCHES_CHANNEL)
            .setSmallIcon(dev.lobha.remapper.R.drawable.ic_stat_remapper)
            .setContentTitle("Open $title")
            .setContentText("Tap to open")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        manager.notify(NotificationIds.LAUNCHES, notification)
    }

    private var launchesChannelCreated = false

    private fun ensureLaunchesChannel() {
        if (launchesChannelCreated) return
        launchesChannelCreated = true
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                NotificationIds.LAUNCHES_CHANNEL,
                "App launches",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Shown when a gesture opens an app while the key service is off"
                setShowBadge(false)
            },
        )
    }

    private fun cameraManager(): CameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    private fun flashId(): String? {
        flashCameraId?.let { return it }
        val manager = cameraManager()
        val id = manager.cameraIdList.firstOrNull { cameraId ->
            manager.getCameraCharacteristics(cameraId)
                .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        flashCameraId = id
        return id
    }

    private fun registerTorchCallback(manager: CameraManager) {
        if (torchCallbackRegistered) return
        torchCallbackRegistered = true
        manager.registerTorchCallback(
            object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == flashCameraId || cameraId == flashId()) {
                        torchOn = enabled
                    }
                }
            },
            Handler(Looper.getMainLooper()),
        )
    }

    companion object {
        private const val TAG = "Remapper"
        private const val STILL_IMAGE_CAMERA = "android.media.action.STILL_IMAGE_CAMERA"
        private const val STILL_IMAGE_CAMERA_SECURE = "android.media.action.STILL_IMAGE_CAMERA_SECURE"

        @Volatile
        private var instance: AndroidSystemActionPort? = null

        /** The one port for the process; torch callback state lives here. */
        fun forContext(context: Context): AndroidSystemActionPort =
            instance ?: synchronized(this) {
                val app = appContextOf(context)
                instance ?: AndroidSystemActionPort(app, BoundKeyResolvers.forContext(app))
                    .also { instance = it }
            }

        private fun appContextOf(context: Context): Context = try {
            context.applicationContext
        } catch (_: Exception) {
            // Unit tests pass a null-base wrapper that must never be touched;
            // production contexts always have an application context.
            context
        }
    }
}
