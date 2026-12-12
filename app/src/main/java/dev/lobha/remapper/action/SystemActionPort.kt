package dev.lobha.remapper.action

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.app.NotificationManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast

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

    fun openCamera()

    fun dispatchMediaKey(keyCode: Int)

    fun ringerMode(): Int

    fun setRingerMode(mode: Int)

    fun canSilent(): Boolean

    fun hasLaunchIntent(packageName: String): Boolean

    fun startApp(packageName: String)
}

/** [SystemActionPort] over the real Android system services (singleton). */
class AndroidSystemActionPort private constructor(private val context: Context) :
    SystemActionPort {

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

    override fun openCamera() {
        // While locked, the secure variant opens the camera without first
        // demanding an unlock; unlocked keeps the normal camera intent.
        val locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        val intent = Intent(if (locked) STILL_IMAGE_CAMERA_SECURE else STILL_IMAGE_CAMERA)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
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
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
        private const val STILL_IMAGE_CAMERA = "android.media.action.STILL_IMAGE_CAMERA"
        private const val STILL_IMAGE_CAMERA_SECURE = "android.media.action.STILL_IMAGE_CAMERA_SECURE"

        @Volatile
        private var instance: AndroidSystemActionPort? = null

        /** The one port for the process; torch callback state lives here. */
        fun forContext(context: Context): AndroidSystemActionPort =
            instance ?: synchronized(this) {
                instance ?: AndroidSystemActionPort(appContextOf(context))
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
