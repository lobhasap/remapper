package dev.lobha.remapper.service

import dev.lobha.remapper.KeyInfo
import dev.lobha.remapper.TriggerEvent
import dev.lobha.remapper.TriggerIdentity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The one status word for the gesture listener, shared by hero and section 02. */
internal enum class GestureStatus { PAUSED, LISTENING, STARTING, OFF }

/** Combines the three gesture-listener facts into the one status word. */
internal fun gestureStatus(running: Boolean, paused: Boolean, enabled: Boolean): GestureStatus =
    when {
        paused -> GestureStatus.PAUSED
        running -> GestureStatus.LISTENING
        enabled -> GestureStatus.STARTING
        else -> GestureStatus.OFF
    }

/**
 * The one owner of live runtime state: recent triggers, last key, gesture
 * paused/running. Previously split across the Events bus and GestureRunState
 * with status recombined at every UI call site; now one module holds the
 * flows and derives gesture status from them. The process-wide instance is
 * [AppRuntime.instance]; tests construct their own instances (the second
 * adapter that makes this seam real).
 */
internal class RuntimeState {

    private val _lastTrigger = MutableStateFlow("")
    val lastTrigger: StateFlow<String> = _lastTrigger.asStateFlow()

    private val _recentTriggers = MutableStateFlow<List<TriggerEvent>>(emptyList())
    val recentTriggers: StateFlow<List<TriggerEvent>> = _recentTriggers.asStateFlow()

    private val _gesturesPaused = MutableStateFlow(false)
    val gesturesPaused: StateFlow<Boolean> = _gesturesPaused.asStateFlow()

    private val _lastKey = MutableStateFlow<KeyInfo?>(null)
    val lastKey: StateFlow<KeyInfo?> = _lastKey.asStateFlow()

    private val _gesturesRunning = MutableStateFlow(false)
    val gesturesRunning: StateFlow<Boolean> = _gesturesRunning.asStateFlow()

    /** True while the gesture practice view is open: the sensor service must not fire actions then. */
    private val _practiceActive = MutableStateFlow(false)
    val practiceActive: StateFlow<Boolean> = _practiceActive.asStateFlow()

    internal fun publishTrigger(identity: TriggerIdentity) {
        _lastTrigger.value = identity.label
        val event = TriggerEvent(identity, System.currentTimeMillis())
        _recentTriggers.value = (listOf(event) + _recentTriggers.value).take(4)
    }

    internal fun publishKey(info: KeyInfo) {
        _lastKey.value = info
    }

    internal fun setGesturesPaused(paused: Boolean) {
        _gesturesPaused.value = paused
    }

    internal fun setGesturesRunning(running: Boolean) {
        _gesturesRunning.value = running
    }

    internal fun setPracticeActive(active: Boolean) {
        _practiceActive.value = active
    }

    /** The derived gesture status for the current running/paused facts. */
    fun gestureStatus(enabled: Boolean): GestureStatus =
        gestureStatus(_gesturesRunning.value, _gesturesPaused.value, enabled)
}

/** The process-wide runtime state shared by both services and the screen. */
internal object AppRuntime {
    val instance: RuntimeState = RuntimeState()
}
