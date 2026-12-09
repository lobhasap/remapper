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

/** One fired trigger with its time, kept only in memory for the hero ticker. */
data class TriggerEvent(
    val label: String,
    val at: Long,
)

/** Everything a reader is allowed to observe from the event bus. */
interface EventReader {
    val lastTrigger: StateFlow<String>
    val recentTriggers: StateFlow<List<TriggerEvent>>
    val gesturesRunning: StateFlow<Boolean>
    val gesturesPaused: StateFlow<Boolean>
    val lastKey: StateFlow<KeyInfo?>
}

/**
 * In-process bus between the services and the UI. Readers only get read-only
 * flows; publishing goes through the write functions below.
 */
object Events : EventReader {

    private val _lastTrigger = MutableStateFlow("")
    override val lastTrigger: StateFlow<String> = _lastTrigger.asStateFlow()

    private val _recentTriggers = MutableStateFlow<List<TriggerEvent>>(emptyList())
    override val recentTriggers: StateFlow<List<TriggerEvent>> = _recentTriggers.asStateFlow()

    private val _gesturesRunning = MutableStateFlow(false)
    override val gesturesRunning: StateFlow<Boolean> = _gesturesRunning.asStateFlow()

    private val _gesturesPaused = MutableStateFlow(false)
    override val gesturesPaused: StateFlow<Boolean> = _gesturesPaused.asStateFlow()

    private val _lastKey = MutableStateFlow<KeyInfo?>(null)
    override val lastKey: StateFlow<KeyInfo?> = _lastKey.asStateFlow()

    internal fun publishTrigger(label: String) {
        _lastTrigger.value = label
        val event = TriggerEvent(label, System.currentTimeMillis())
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
