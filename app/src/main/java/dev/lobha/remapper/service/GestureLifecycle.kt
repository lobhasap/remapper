package dev.lobha.remapper.service

import android.content.Context
import dev.lobha.remapper.Config

/** What the listener should do to match the stored preference. */
enum class GestureStep { START, STOP, NONE }

fun gestureStep(enabled: Boolean, running: Boolean): GestureStep = when {
    enabled && !running -> GestureStep.START
    !enabled && running -> GestureStep.STOP
    else -> GestureStep.NONE
}

/**
 * Keep-alive guidance visibility: gestures are wanted on, but battery
 * optimization can still kill the listener (the classic OEM silent-death
 * case). Pure so the verdict matrix is unit-tested.
 */
fun livenessGuidanceVisible(gesturesEnabled: Boolean, ignoringBatteryOptimizations: Boolean): Boolean =
    gesturesEnabled && !ignoringBatteryOptimizations

/**
 * The one owner of the motion-listener lifecycle. Boot, app start, package
 * replacement and the settings screen all reconcile through here. Starts
 * are guarded: a refused start (background-start restrictions, OEM kills
 * racing the start) is reported via the return value and logged instead
 * of crashing the caller — true means the listener now matches the
 * preference (running, stopped as wanted, or already matched).
 */
object GestureLifecycle {

    /** Starts or stops the listener so it matches [enabled] (default: the preference). */
    fun apply(context: Context, enabled: Boolean = Config(context).settings().gesturesEnabled): Boolean =
        when (gestureStep(enabled, AppRuntime.instance.gesturesRunning.value)) {
            GestureStep.START -> GestureService.start(context)
            GestureStep.STOP -> {
                GestureService.stop(context)
                true
            }
            GestureStep.NONE -> true
        }
}
