package dev.lobha.remapper.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.app.KeyguardManager
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import dev.lobha.remapper.ActionParams
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Config
import dev.lobha.remapper.Events
import dev.lobha.remapper.KeyInfo
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.action.ActionRunner
import dev.lobha.remapper.action.CameraShutter
import dev.lobha.remapper.action.Haptics

/**
 * Owns the Essential Key.
 *
 * Nothing Phone (3) delivers the key as KeyEvent.KEYCODE_UNKNOWN with scanCode 250,
 * so the stable identifier is the scan code, optionally scoped to the device id.
 */
class KeyAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    private var pressCount = 0
    private var longFired = false
    private var pendingResolve: Runnable? = null
    private var pendingLong: Runnable? = null
    private var foregroundPackage: String? = null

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
                resetPress()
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
                    longFired = false
                    scheduleLongPress(config)
                }
            }

            KeyEvent.ACTION_UP -> {
                cancelLongPress()
                if (longFired) {
                    longFired = false
                    pressCount = 0
                } else {
                    pressCount++
                    scheduleResolve(config)
                }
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
        resetPress()
        super.onDestroy()
    }

    /** Forgets any half-finished multi-press so the next key press starts clean. */
    private fun resetPress() {
        cancelLongPress()
        pendingResolve?.let(handler::removeCallbacks)
        pendingResolve = null
        pressCount = 0
        longFired = false
    }

    private fun matches(event: KeyEvent, config: Config): Boolean {
        if (config.scanCode <= 0) return false
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return false
        if (event.scanCode != config.scanCode) return false
        if (config.deviceId > 0 && event.deviceId != config.deviceId) return false
        return true
    }

    private fun scheduleLongPress(config: Config) {
        cancelLongPress()
        val runnable = Runnable {
            longFired = true
            pendingResolve?.let(handler::removeCallbacks)
            pendingResolve = null
            pressCount = 0
            fire(Trigger.KEY_LONG, config)
        }
        pendingLong = runnable
        handler.postDelayed(runnable, config.longPressMs.toLong())
    }

    private fun cancelLongPress() {
        pendingLong?.let(handler::removeCallbacks)
        pendingLong = null
    }

    private fun scheduleResolve(config: Config) {
        pendingResolve?.let(handler::removeCallbacks)
        val runnable = Runnable { resolve(config) }
        pendingResolve = runnable
        handler.postDelayed(runnable, config.multiPressMs.toLong())
    }

    private fun resolve(config: Config) {
        val count = pressCount
        pressCount = 0
        pendingResolve = null
        when {
            count >= 3 -> fire(Trigger.KEY_TRIPLE, config)
            count == 2 -> fire(Trigger.KEY_DOUBLE, config)
            count == 1 -> fire(Trigger.KEY_SINGLE, config)
        }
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
