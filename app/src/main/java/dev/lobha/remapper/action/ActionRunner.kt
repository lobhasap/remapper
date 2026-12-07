package dev.lobha.remapper.action

import android.accessibilityservice.AccessibilityService
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.service.KeyAccessibilityService

/**
 * Runs one [ActionSpec]. Kept deliberately stateless apart from the torch flag so a
 * foreground-service gesture and an accessibility-service key press behave the same.
 */
object ActionRunner {

    private const val TAG = "Remapper"
    private const val STILL_IMAGE_CAMERA = "android.media.action.STILL_IMAGE_CAMERA"

    @Volatile
    private var torchOn = false
    private var torchCallbackRegistered = false

    fun run(context: Context, service: KeyAccessibilityService?, spec: ActionSpec) {
        if (spec.type == ActionType.NONE) return
        try {
            when (spec.type) {
                ActionType.NONE -> Unit
                ActionType.TORCH -> toggleTorch(context)
                ActionType.CAMERA -> openCamera(context)
                ActionType.SCREENSHOT -> takeScreenshot(context, service)
                ActionType.PLAY_PAUSE -> mediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                ActionType.NEXT_TRACK -> mediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
                ActionType.PREV_TRACK -> mediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                ActionType.VIBRATE -> toggleVibrate(context)
                ActionType.HOME -> global(context, service, AccessibilityService.GLOBAL_ACTION_HOME)
                ActionType.BACK -> global(context, service, AccessibilityService.GLOBAL_ACTION_BACK)
                ActionType.RECENTS -> global(context, service, AccessibilityService.GLOBAL_ACTION_RECENTS)
                ActionType.OPEN_APP -> openApp(context, spec.arg)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Action ${spec.type} failed", t)
            toast(context, "${spec.type.label} failed")
        }
    }

    // ---------------------------------------------------------------- individual actions

    private fun toggleTorch(context: Context) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        registerTorchCallback(manager)
        val id = manager.cameraIdList.firstOrNull { cameraId ->
            manager.getCameraCharacteristics(cameraId)
                .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: run {
            toast(context, "This device has no flash")
            return
        }
        manager.setTorchMode(id, !torchOn)
    }

    private fun registerTorchCallback(manager: CameraManager) {
        if (torchCallbackRegistered) return
        torchCallbackRegistered = true
        manager.registerTorchCallback(
            object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    torchOn = enabled
                }
            },
            Handler(Looper.getMainLooper()),
        )
    }

    private fun openCamera(context: Context) {
        val intent = Intent(STILL_IMAGE_CAMERA)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun openApp(context: Context, packageName: String) {
        if (packageName.isBlank()) {
            toast(context, "No app chosen yet")
            return
        }
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (intent == null) {
            toast(context, "That app is not installed any more")
            return
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun global(context: Context, service: KeyAccessibilityService?, action: Int) {
        if (service == null) {
            toast(context, "Enable the accessibility service first")
            return
        }
        service.performGlobalAction(action)
    }

    private fun mediaKey(context: Context, code: Int) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun toggleVibrate(context: Context) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.ringerMode = when (audio.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            else -> AudioManager.RINGER_MODE_NORMAL
        }
    }

    // ------------------------------------------------------------------- screenshots

    private fun takeScreenshot(context: Context, service: KeyAccessibilityService?) {
        if (service == null) {
            toast(context, "Enable the accessibility service first")
            return
        }
        service.takeScreenshot(
            android.view.Display.DEFAULT_DISPLAY,
            context.mainExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val buffer = result.hardwareBuffer
                    val bitmap = try {
                        Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            ?.copy(Bitmap.Config.ARGB_8888, false)
                    } finally {
                        buffer.close()
                    }
                    if (bitmap == null) {
                        toast(context, "Screenshot failed")
                        return
                    }
                    saveScreenshot(context, bitmap)
                }

                override fun onFailure(errorCode: Int) {
                    toast(context, "Screenshot failed ($errorCode)")
                }
            },
        )
    }

    private fun saveScreenshot(context: Context, bitmap: Bitmap) {
        val resolver = context.contentResolver
        val name = "remapper-${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/Remapper",
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri: Uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: run {
                toast(context, "Could not save screenshot")
                return
            }
        try {
            resolver.openOutputStream(uri)?.use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            toast(context, "Screenshot saved")
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
    }

    private fun toast(context: Context, message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}
