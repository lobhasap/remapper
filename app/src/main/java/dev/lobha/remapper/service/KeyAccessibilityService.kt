package dev.lobha.remapper.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.app.KeyguardManager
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
import dev.lobha.remapper.Events
import dev.lobha.remapper.KeyInfo
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.action.CameraKey
import dev.lobha.remapper.action.CameraShutter
import dev.lobha.remapper.action.GlobalAction
import dev.lobha.remapper.action.KeyActions
import dev.lobha.remapper.action.ScreenshotSaver
import dev.lobha.remapper.action.discoverCameraPackages

/**
 * Owns the Essential Key.
 *
 * Nothing Phone (3) delivers the key as KeyEvent.KEYCODE_UNKNOWN with scanCode 250,
 * so the stable identifier is the scan code, optionally scoped to the device id.
 */
class KeyAccessibilityService : AccessibilityService(), KeyActions {

    private val handler = Handler(Looper.getMainLooper())

    /** Screenshot copy + PNG encode run here, never on the main thread. */
    private val screenshotExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    private lateinit var press: PressResolver
    private val keyLatch = KeyDecisionLatch()
    private lateinit var cameraKey: CameraKey
    private lateinit var runtime: TriggerRuntime
    private lateinit var config: Config

    /** Runs the press machine forward when a deadline passes. */
    private val tick = object : Runnable {
        override fun run() {
            press.onTick(SystemClock.uptimeMillis())?.let { fire(it) }
            scheduleNext()
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        config = Config(this)
        press = PressResolver(config.longPressMs.toLong(), config.multiPressMs.toLong())
        cameraKey = buildCameraKey()
        runtime = TriggerRuntime.forKey(this) { cameraKey.tap() }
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
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
                isLearnableKeyCode(event.keyCode)
            ) {
                config.learning = false
                config.scanCode = event.scanCode
                config.deviceId = event.deviceId
            }
            return false
        }

        if (!matches(event, config)) return false

        val settings = config.settings()
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val freshDown = isDown && event.repeatCount == 0

        // Latch the DOWN decision: repeats and the matching UP reuse it, so
        // battery level, lock state or camera foreground flipping mid-press
        // cannot split one physical press into two different decisions.
        val decision = keyLatch.decide(isDown, freshDown) {
            when {
                // Fully disabled: leave the press to the system instead of swallowing it.
                runtime.batteryBlocks(
                    TriggerInput.KEY,
                    settings,
                    BatteryStatus.levelPercent(this),
                    BatteryStatus.saverOn(this),
                ) -> KeyDownDecision.BLOCKED

                // In a camera app the key becomes a shutter: tap the on-screen
                // button for apps that ignore the hardware key entirely (the
                // Nothing camera does). "Ignore key" wins on the lock screen,
                // so a pocket press cannot take a photo.
                runtime.dispatchShutter(
                    settings,
                    getSystemService(KeyguardManager::class.java).isKeyguardLocked,
                    cameraKey.isCameraInFront(),
                    freshDown,
                ) -> KeyDownDecision.SHUTTER

                else -> KeyDownDecision.NORMAL
            }
        }

        when (decision) {
            KeyDownDecision.BLOCKED -> return false

            KeyDownDecision.SHUTTER -> {
                press.reset()
                handler.removeCallbacks(tick)
                // Own the key completely here, so no mapped shortcut fires over the camera.
                return true
            }

            KeyDownDecision.NORMAL -> {
                when (event.action) {
                    KeyEvent.ACTION_DOWN -> {
                        if (freshDown) {
                            press.onDown(event.eventTime)
                            scheduleNext()
                        }
                    }

                    KeyEvent.ACTION_UP -> {
                        press.onUp(event.eventTime)
                        scheduleNext()
                    }
                }
                return settings.consumeKey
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
            // Cheap single-key check first: window changes are frequent, and a
            // full settings snapshot only matters when the guard is on.
            if (config.paymentGuard &&
                PaymentGuard.shouldPause(config.settings(), pkg, packageName)
            ) {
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
        press.reset()
        keyLatch.reset()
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
        if (config.deviceId > 0 && event.deviceId != config.deviceId) {
            // Runtime device ids can change across reboots/updates. If the
            // stored device no longer exists, fall back to scan code alone
            // instead of silently never matching again.
            val storedDeviceKnown =
                android.view.InputDevice.getDeviceIds().contains(config.deviceId)
            if (storedDeviceKnown) return false
        }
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
                    screenshotExecutor.execute {
                        val bitmap = try {
                            Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                                ?.copy(Bitmap.Config.ARGB_8888, false)
                        } catch (t: Throwable) {
                            Log.w(TAG, "screenshot copy failed", t)
                            null
                        } finally {
                            buffer.close()
                        }
                        if (bitmap == null) {
                            handler.post {
                                Toast.makeText(
                                    this@KeyAccessibilityService,
                                    "Screenshot failed",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            return@execute
                        }
                        ScreenshotSaver.save(this@KeyAccessibilityService, bitmap)
                    }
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

    private fun fire(trigger: Trigger) {
        runtime.fire(TriggerInput.KEY, trigger)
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
