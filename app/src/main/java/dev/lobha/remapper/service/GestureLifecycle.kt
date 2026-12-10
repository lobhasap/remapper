package dev.lobha.remapper.service

import android.content.Context
import dev.lobha.remapper.Config
import kotlinx.coroutines.flow.StateFlow

/**
 * Facade over the shared [AppRuntime.instance] running flow: the sensor
 * module writes it on create/destroy; the lifecycle reads it to decide
 * start/stop, and the UI reads it through the GestureControl seam.
 */
object GestureRunState {

    val running: StateFlow<Boolean> = AppRuntime.instance.gesturesRunning

    internal fun setRunning(value: Boolean) {
        AppRuntime.instance.setGesturesRunning(value)
    }
}

/** What the listener should do to match the stored preference. */
enum class GestureStep { START, STOP, NONE }

fun gestureStep(enabled: Boolean, running: Boolean): GestureStep = when {
    enabled && !running -> GestureStep.START
    !enabled && running -> GestureStep.STOP
    else -> GestureStep.NONE
}

/**
 * The one owner of the motion-listener lifecycle. Boot, app start, package
 * replacement and the settings screen all reconcile through here.
 */
object GestureLifecycle {

    /** Starts or stops the listener so it matches [enabled] (default: the preference). */
    fun apply(context: Context, enabled: Boolean = Config(context).gesturesEnabled) {
        when (gestureStep(enabled, GestureRunState.running.value)) {
            GestureStep.START -> GestureService.start(context)
            GestureStep.STOP -> GestureService.stop(context)
            GestureStep.NONE -> Unit
        }
    }
}
