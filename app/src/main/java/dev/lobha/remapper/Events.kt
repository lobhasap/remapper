package dev.lobha.remapper

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
 * In-process bus between the services and the UI. Concrete on purpose: the
 * former reader interface had exactly one implementation, so it was a
 * hypothetical seam; screen state consolidation (RemapperState) is where a
 * second adapter would justify bringing an interface back.
 */
object Events {

    private val _lastTrigger = MutableStateFlow("")
    val lastTrigger: StateFlow<String> = _lastTrigger.asStateFlow()

    private val _recentTriggers = MutableStateFlow<List<TriggerEvent>>(emptyList())
    val recentTriggers: StateFlow<List<TriggerEvent>> = _recentTriggers.asStateFlow()

    private val _gesturesRunning = MutableStateFlow(false)
    val gesturesRunning: StateFlow<Boolean> = _gesturesRunning.asStateFlow()

    private val _gesturesPaused = MutableStateFlow(false)
    val gesturesPaused: StateFlow<Boolean> = _gesturesPaused.asStateFlow()

    private val _lastKey = MutableStateFlow<KeyInfo?>(null)
    val lastKey: StateFlow<KeyInfo?> = _lastKey.asStateFlow()

    internal fun publishTrigger(identity: TriggerIdentity) {
        _lastTrigger.value = identity.label
        val event = TriggerEvent(identity, System.currentTimeMillis())
        _recentTriggers.value = (listOf(event) + _recentTriggers.value).take(4)
    }

    internal fun publishKey(info: KeyInfo) {
        _lastKey.value = info
    }

    internal fun setGesturesRunning(running: Boolean) {
        _gesturesRunning.value = running
    }

    internal fun setGesturesPaused(paused: Boolean) {
        _gesturesPaused.value = paused
    }
}
