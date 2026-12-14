package dev.lobha.remapper.action

import android.content.Context
import android.media.AudioManager
import android.util.Log
import android.view.KeyEvent
import dev.lobha.remapper.ActionParams
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType

/**
 * Runs one [ActionSpec]. The dispatch table lives here; every Android system
 * edge sits behind [SystemActionPort] and every accessibility capability
 * behind [KeyActions], so the whole table is testable with fakes on the JVM.
 */
object ActionRunner {

    private const val TAG = "Remapper"

    fun run(context: Context, actions: KeyActions?, spec: ActionSpec, locked: Boolean) {
        run(AndroidSystemActionPort.forContext(context), actions, spec, locked)
    }

    internal fun run(port: SystemActionPort, actions: KeyActions?, spec: ActionSpec, locked: Boolean) {
        if (spec.type == ActionType.NONE) return
        try {
            when (spec.type) {
                ActionType.NONE -> Unit
                ActionType.TORCH -> toggleTorch(port)
                ActionType.CAMERA -> port.openCamera(locked)
                ActionType.CAMERA_SHUTTER -> shutter(port, actions)
                ActionType.SCREENSHOT -> screenshot(port, actions)
                ActionType.PLAY_PAUSE -> mediaKey(port, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                ActionType.NEXT_TRACK -> mediaKey(port, KeyEvent.KEYCODE_MEDIA_NEXT)
                ActionType.PREV_TRACK -> mediaKey(port, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                ActionType.VIBRATE -> toggleVibrate(port)
                ActionType.RINGER_CYCLE -> cycleRinger(port)
                ActionType.LOCK_SCREEN -> global(port, actions, GlobalAction.LOCK_SCREEN)
                ActionType.HOME -> global(port, actions, GlobalAction.HOME)
                ActionType.BACK -> global(port, actions, GlobalAction.BACK)
                ActionType.RECENTS -> global(port, actions, GlobalAction.RECENTS)
                ActionType.OPEN_APP ->
                    openApp(port, (spec.params as? ActionParams.App)?.packageName.orEmpty())
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Action ${spec.type} failed", t)
            port.toast("${spec.type.label} failed")
        }
    }

    /** Next mode in ring → vibrate → (silent) cycle; pure, so it is tested. */
    internal fun nextRingerMode(current: Int, canSilent: Boolean): Int {
        val order = if (canSilent) {
            listOf(
                AudioManager.RINGER_MODE_NORMAL,
                AudioManager.RINGER_MODE_VIBRATE,
                AudioManager.RINGER_MODE_SILENT,
            )
        } else {
            listOf(AudioManager.RINGER_MODE_NORMAL, AudioManager.RINGER_MODE_VIBRATE)
        }
        val index = order.indexOf(current).coerceAtLeast(-1)
        return order[(index + 1) % order.size]
    }

    // ---------------------------------------------------------------- individual actions

    private fun toggleTorch(port: SystemActionPort) {
        if (!port.hasFlash()) {
            port.toast("This device has no flash")
            return
        }
        port.setTorch(!port.isTorchOn())
    }

    private fun shutter(port: SystemActionPort, actions: KeyActions?) {
        if (actions == null) {
            port.toast("Enable the accessibility service first")
            return
        }
        // A mapped shutter action must never tap whatever app happens
        // to be in front: only a recognized camera window may be tapped.
        if (!actions.isCameraInFront()) {
            port.toast("Open a camera app first")
            return
        }
        if (!actions.tapShutter()) {
            port.toast("No camera shutter on screen")
        }
    }

    private fun openApp(port: SystemActionPort, packageName: String) {
        if (packageName.isBlank()) {
            port.toast("No app chosen yet")
            return
        }
        if (!port.hasLaunchIntent(packageName)) {
            port.toast("That app is not installed any more")
            return
        }
        port.startApp(packageName)
    }

    private fun global(port: SystemActionPort, actions: KeyActions?, action: GlobalAction) {
        if (actions == null) {
            port.toast("Enable the accessibility service first")
            return
        }
        actions.global(action)
    }

    private fun mediaKey(port: SystemActionPort, code: Int) {
        port.dispatchMediaKey(code)
    }

    private fun toggleVibrate(port: SystemActionPort) {
        port.setRingerMode(
            when (port.ringerMode()) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                else -> AudioManager.RINGER_MODE_NORMAL
            },
        )
    }

    /** Ring → vibrate → silent, but only offers silent when DND access is granted. */
    private fun cycleRinger(port: SystemActionPort) {
        port.setRingerMode(nextRingerMode(port.ringerMode(), port.canSilent()))
    }

    // ------------------------------------------------------------------- screenshots

    private fun screenshot(port: SystemActionPort, actions: KeyActions?) {
        if (actions == null) {
            port.toast("Enable the accessibility service first")
            return
        }
        // The system flow (same as volume down + power) shows the preview with
        // share, edit and delete, so prefer it over saving silently.
        if (actions.global(GlobalAction.SCREENSHOT)) return
        if (!actions.captureScreen()) port.toast("Screenshot failed")
    }
}
