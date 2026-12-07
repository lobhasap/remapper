package dev.lobha.remapper.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import dev.lobha.remapper.ActionParams
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Config
import dev.lobha.remapper.Events
import dev.lobha.remapper.KeyInfo
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.action.ActionRunner
import dev.lobha.remapper.action.CameraShutter
import dev.lobha.remapper.action.GlobalAction
import dev.lobha.remapper.action.Haptics
import dev.lobha.remapper.action.KeyActions
import dev.lobha.remapper.action.ScreenshotSaver

/**
 * Owns the Essential Key.
 *
 * Nothing Phone (3) delivers the key as KeyEvent.KEYCODE_UNKNOWN with scanCode 250,
 * so the stable identifier is the scan code, optionally scoped to the device id.
 */
class KeyAccessibilityService : AccessibilityService(), KeyActions {

    private val handler = Handler(Looper.getMainLooper())

    private lateinit var press: PressResolver
    private var foregroundPackage: String? = null

    /** Runs the press machine forward when a deadline passes. */
    private val tick = object : Runnable {
        override fun run() {
            press.onTick(SystemClock.uptimeMillis())?.let { fire(it, Config(this@KeyAccessibilityService)) }
            scheduleNext()
        }
    }

    /** Packages that act as a camera: known ones plus whatever handles a camera intent. */
    private val cameraPackages: Set<String> by lazy {
        val found = mutableSetOf(
            "com.nothing.camera",
            "com.android.camera",
            "com.android.camera2",
            "com.google.android.GoogleCamera",
            "com.sec.android.app.camera",
        )
        listOf(
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA,
            MediaStore.INTENT_ACTION_VIDEO_CAMERA,
            MediaStore.ACTION_IMAGE_CAPTURE,
        ).forEach { action ->
            packageManager.queryIntentActivities(Intent(action), 0).forEach {
                found += it.activityInfo.packageName
            }
        }
        found
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        val config = Config(this)
        press = PressResolver(config.longPressMs.toLong(), config.multiPressMs.toLong())
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val config = Config(this)
        if (!config.enabled) return false

        if (event.scanCode == config.scanCode || config.learning) {
            Events.publishKey(
                KeyInfo(
                    scanCode = event.scanCode,
                    keyCode = event.keyCode,
                    deviceId = event.deviceId,
                    action = event.action,
                    at = System.currentTimeMillis(),
                ),
            )
            Log.d(
                TAG,
                "key candidate: action=${event.action} scan=${event.scanCode} " +
                    "code=${event.keyCode} device=${event.deviceId} repeat=${event.repeatCount}",
            )
        }

        if (config.learning) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                config.learning = false
                config.scanCode = event.scanCode
                config.deviceId = event.deviceId
            }
            return false
        }

        if (!matches(event, config)) return false

        // In a camera app the key becomes a shutter: tap the on-screen button for
        // apps that ignore the hardware key entirely (the Nothing camera does).
        if (config.cameraShutterMode) {
            val pkg = rootInActiveWindow?.packageName?.toString() ?: foregroundPackage
            if (pkg != null && pkg in cameraPackages) {
                press.reset()
                handler.removeCallbacks(tick)
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    val handled = CameraShutter.tap(this)
                    Log.i(TAG, "camera shutter in $pkg handled=$handled")
                    if (handled) Events.publishTrigger("Camera shutter")
                }
                // Own the key completely here, so no mapped shortcut fires over the camera.
                return true
            }
        }

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0) {
                    press.onDown(event.eventTime)
                    scheduleNext()
                }
            }

            KeyEvent.ACTION_UP -> {
                press.onUp(event.eventTime)
                scheduleNext()
            }
        }
        return config.consumeKey
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            e.packageName?.let { foregroundPackage = it.toString() }
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacks(tick)
        press.reset()
        super.onDestroy()
    }

    /** Schedules the next press-machine deadline, if any. */
    private fun scheduleNext() {
        handler.removeCallbacks(tick)
        val deadline = press.nextDeadline() ?: return
        handler.postAtTime(tick, deadline)
    }

    private fun matches(event: KeyEvent, config: Config): Boolean {
        if (config.scanCode <= 0) return false
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return false
        if (event.scanCode != config.scanCode) return false
        if (config.deviceId > 0 && event.deviceId != config.deviceId) return false
        return true
    }

    // ------------------------------------------------------------ action capabilities

    override fun global(action: GlobalAction): Boolean = performGlobalAction(
        when (action) {
            GlobalAction.HOME -> GLOBAL_ACTION_HOME
            GlobalAction.BACK -> GLOBAL_ACTION_BACK
            GlobalAction.RECENTS -> GLOBAL_ACTION_RECENTS
            GlobalAction.LOCK_SCREEN -> GLOBAL_ACTION_LOCK_SCREEN
            GlobalAction.SCREENSHOT -> GLOBAL_ACTION_TAKE_SCREENSHOT
        },
    )

    override fun tapShutter(): Boolean = CameraShutter.tap(this)

    override fun captureScreen(): Boolean {
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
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
                        Toast.makeText(
                            this@KeyAccessibilityService,
                            "Screenshot failed",
                            Toast.LENGTH_SHORT,
                        ).show()
                        return
                    }
                    ScreenshotSaver.save(this@KeyAccessibilityService, bitmap)
                }

                override fun onFailure(errorCode: Int) {
                    Toast.makeText(
                        this@KeyAccessibilityService,
                        "Screenshot failed ($errorCode)",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
        )
        return true
    }

    private fun fire(trigger: Trigger, config: Config) {
        val spec = config.actionFor(trigger)
        if (spec.type == ActionType.NONE) return
        if (config.onlyWhenUnlocked &&
            getSystemService(KeyguardManager::class.java).isKeyguardLocked
        ) {
            return
        }
        val target = (spec.params as? ActionParams.App)?.packageName
        Log.i(
            TAG,
            "trigger ${trigger.label} -> ${spec.type}${if (!target.isNullOrBlank()) " ($target)" else ""}",
        )
        Events.publishTrigger(trigger.label)
        Haptics.tick(this, config.hapticStrength)
        ActionRunner.run(this, this, spec)
    }

    companion object {
        private const val TAG = "Remapper"
        @Volatile
        var instance: KeyAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, KeyAccessibilityService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
        }
    }
}
