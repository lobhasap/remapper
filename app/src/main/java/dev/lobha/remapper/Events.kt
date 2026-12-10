package dev.lobha.remapper

import dev.lobha.remapper.service.AppRuntime
import kotlinx.coroutines.flow.StateFlow

/** One raw hardware event, kept only in memory for the Key test panel. */
data class KeyInfo(
    val scanCode: Int,
    val keyCode: Int,
    val deviceId: Int,
    val action: Int,
    val at: Long,
)

/**
 * Who fired. Structured identity crosses the bus instead of a display label,
 * so consumers match exhaustively on the enum — renaming a label can never
 * silently break the hero patterns or the ticker again.
 */
sealed interface TriggerIdentity {
    data class Fired(val trigger: Trigger) : TriggerIdentity
    data object CameraShutter : TriggerIdentity

    val label: String
        get() = when (this) {
            is Fired -> trigger.label
            CameraShutter -> "Camera shutter"
        }
}

/** One fired trigger with its time, kept only in memory for the hero ticker. */
data class TriggerEvent(
    val identity: TriggerIdentity,
    val at: Long,
) {
    val label: String get() = identity.label
}

/**
 * Facade over the shared [AppRuntime.instance] runtime-state module, which
 * owns the flows. This object remains the historical entry point for
 * publishers and the screen; new code can take a `RuntimeState` instance
 * directly at its seam.
 */
object Events {

    val lastTrigger: StateFlow<String> = AppRuntime.instance.lastTrigger

    val recentTriggers: StateFlow<List<TriggerEvent>> = AppRuntime.instance.recentTriggers

    val gesturesPaused: StateFlow<Boolean> = AppRuntime.instance.gesturesPaused

    val practiceActive: StateFlow<Boolean> = AppRuntime.instance.practiceActive

    val lastKey: StateFlow<KeyInfo?> = AppRuntime.instance.lastKey

    internal fun publishTrigger(identity: TriggerIdentity) {
        AppRuntime.instance.publishTrigger(identity)
    }

    internal fun publishKey(info: KeyInfo) {
        AppRuntime.instance.publishKey(info)
    }

    internal fun setGesturesPaused(paused: Boolean) {
        AppRuntime.instance.setGesturesPaused(paused)
    }

    internal fun setPracticeActive(active: Boolean) {
        AppRuntime.instance.setPracticeActive(active)
    }
}
