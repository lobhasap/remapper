package dev.lobha.remapper.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import dev.lobha.remapper.Config
import dev.lobha.remapper.KeyInfo
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.action.CameraKey
import dev.lobha.remapper.action.CameraShutter
import dev.lobha.remapper.action.KeyActionsAdapter
import dev.lobha.remapper.action.ScreenshotSaver
import dev.lobha.remapper.action.discoverCameraPackages

/**
 * Owns the Essential Key.
 *
 * Nothing Phone (3) delivers the key as KeyEvent.KEYCODE_UNKNOWN with scanCode 250,
 * so the stable identifier is the scan code, optionally scoped to the device id.
 */
class KeyAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    private lateinit var session: PressSession
    private lateinit var cameraKey: CameraKey
    private lateinit var runtime: TriggerRuntime
    private lateinit var config: Config

    /**
     * Production KeyActions adapter (globals, shutter tap, screenshot
     * pipeline), owned here and wired into the key runtime; the gesture
     * service reaches it via [instance] for its own actions. Null only
     * in the brief window before onCreate wires it.
     */
    internal var keyActions: KeyActionsAdapter<Bitmap>? = null

    /** Payment-guard foreground verdicts (pause trigger); execution stays with the keeper. */
    private val paymentVerdicts = PaymentForegroundVerdicts(
        paymentGuardArmed = { config.paymentGuard },
        settings = { config.settings() },
        ownPackage = { packageName },
    )

    /** Runs the press machine forward when a deadline passes. */
    private val tick = object : Runnable {
        override fun run() {
            session.onTick(SystemClock.uptimeMillis())?.let { fire(it) }
            scheduleNext()
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        config = Config(this)
        cameraKey = buildCameraKey()
        keyActions = KeyActionsAdapter(
            performGlobal = { action -> performGlobalAction(action) },
            tapShutterPort = { cameraKey.tap() },
            isCameraInFrontPort = { cameraKey.isCameraInFront() },
            takeScreenshot = { onBitmap, onFailure ->
                this@KeyAccessibilityService.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                            val buffer = result.hardwareBuffer
                            val bitmap = try {
                                Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            } catch (t: Throwable) {
                                Log.w(TAG, "screenshot copy failed", t)
                                null
                            }
                            if (bitmap != null) {
                                // The wrapped bitmap shares the hardware
                                // buffer's memory: hand over its release
                                // for the adapter to run after copying.
                                onBitmap(bitmap) { buffer.close() }
                            } else {
                                buffer.close()
                                onFailure("Screenshot failed")
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            onFailure("Screenshot failed ($errorCode)")
                        }
                    },
                )
            },
            screenshotExecutor = java.util.concurrent.Executors.newSingleThreadExecutor(),
            copyBitmap = { it.copy(Bitmap.Config.ARGB_8888, false) },
            saveScreenshot = { ScreenshotSaver.save(this, it) },
            toast = { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() },
            log = { Log.w(TAG, it) },
        )
        runtime = TriggerRuntime.forKey(this, { cameraKey.tap() }, keyActions)
        session = PressSession(
            resolver = PressResolver(config.longPressMs.toLong(), config.multiPressMs.toLong()),
            latch = KeyDecisionLatch(),
            storedScanCode = { config.keyIdentity.scanCode },
            storedDeviceId = { config.keyIdentity.deviceId },
            deviceExists = { android.view.InputDevice.getDeviceIds().contains(it) },
            learning = { config.keyIdentity.isLearning },
            onLearned = { scanCode, deviceId ->
                config.keyIdentity.onLearned(scanCode, deviceId)
            },
            captureSnapshot = { GuardSignalReader.read(this, config) },
            batteryBlocked = { snapshot ->
                runtime.batteryBlocks(
                    TriggerInput.KEY,
                    snapshot.settings,
                    snapshot.levelPercent,
                    snapshot.saverOn,
                )
            },
            shutterOwned = { snapshot, freshDown ->
                runtime.dispatchShutter(
                    snapshot.settings,
                    snapshot.locked,
                    cameraKey.isCameraInFront(),
                    freshDown,
                )
            },
        )
    }

    private fun buildCameraKey() = CameraKey(
        discoverPackages = { discoverCameraPackages(packageManager) },
        windowPackage = { rootInActiveWindow?.packageName?.toString() },
        tapShutter = { CameraShutter.tap(this) },
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        // Camera apps installed since onCreate should be recognised too.
        cameraKey = buildCameraKey()
        // Back on the list by any path (Settings, tile, restore): no longer paused.
        AccessibilityKeeper.noteServiceEnabled(this)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {

        if (event.scanCode == config.keyIdentity.scanCode || config.keyIdentity.isLearning) {
            AppRuntime.instance.publishKey(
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

        return when (
            val outcome = session.onKeyEvent(
                PressKeyEvent(
                    scanCode = event.scanCode,
                    keyCode = event.keyCode,
                    deviceId = event.deviceId,
                    actionDown = event.action == KeyEvent.ACTION_DOWN,
                    actionUp = event.action == KeyEvent.ACTION_UP,
                    repeatCount = event.repeatCount,
                    eventTimeMs = event.eventTime,
                ),
            )
        ) {
            PressOutcome.PassThrough -> false

            PressOutcome.ShutterOwned -> {
                handler.removeCallbacks(tick)
                // Own the key completely here, so no mapped shortcut fires over the camera.
                true
            }

            is PressOutcome.Consumed -> {
                scheduleNext()
                outcome.consume
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = e.packageName?.toString()
            cameraKey.onForeground(pkg.orEmpty())
            // Payment guard: a watched banking/UPI app is in front, so take this
            // service off the accessibility list before it can be flagged. The
            // gesture listener (or the tile/notification) puts it back afterwards.
            // The verdicts module owns the cheap armed check + snapshot read.
            if (paymentVerdicts.shouldPause(pkg)) {
                Log.i(TAG, "payment app in front ($pkg); pausing key service")
                AccessibilityKeeper.pause(this)
            }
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
        session.reset()
        keyActions?.close()
        super.onDestroy()
    }

    /** Schedules the next press-machine deadline, if any. */
    private fun scheduleNext() {
        handler.removeCallbacks(tick)
        val deadline = session.nextDeadline() ?: return
        handler.postAtTime(tick, deadline)
    }

    private fun fire(trigger: Trigger) {
        // Fire with the press's down-time snapshot: one physical press is
        // decided once, at DOWN, not re-read at resolution time.
        runtime.fire(TriggerInput.KEY, trigger, snapshot = session.fireSnapshot())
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
