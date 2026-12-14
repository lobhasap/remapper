package dev.lobha.remapper.service

import dev.lobha.remapper.Settings

/** Why gestures are paused: the battery guard, or the lock guard. */
internal enum class PauseReason { BATTERY, LOCK }

/** Signals the pause verdict is computed from, read fresh on every refresh. */
internal data class PauseSignals(
    val settings: Settings,
    val locked: Boolean,
    val levelPercent: Int,
    val saverOn: Boolean,
)

internal data class PauseVerdict(val paused: Boolean, val reason: PauseReason?)

/**
 * Pure pause verdict. Battery first, then lock — the precedence the old
 * conflated boolean always had, now with the reason attached so the
 * notification (and any future UI) can say which guard paused.
 */
internal fun evaluatePause(signals: PauseSignals): PauseVerdict = when {
    BatteryPolicy.paused(signals.settings, signals.levelPercent, signals.saverOn) ->
        PauseVerdict(paused = true, reason = PauseReason.BATTERY)

    signals.settings.ignoreGesturesWhenLocked && signals.locked ->
        PauseVerdict(paused = true, reason = PauseReason.LOCK)

    else -> PauseVerdict(paused = false, reason = null)
}

/**
 * The one owner of "gestures paused". Previously the same boolean was
 * stored in three places (listener field, feed flag, runtime-state flow)
 * and hand-sequenced by the adapter, which briefly registered sensors
 * unpaused at startup and mislabeled lock pauses as battery pauses.
 * Here one module computes the verdict from fresh signals and propagates
 * it atomically to feed suppression, runtime state, and the change
 * callback (notification rebuild); unchanged verdicts write nothing.
 */
internal class GesturePauseController(
    private val readSignals: () -> PauseSignals,
    private val applyFeedPaused: (Boolean) -> Unit,
    private val publishPaused: (Boolean) -> Unit,
    private val onPausedChanged: () -> Unit,
) {

    private var verdict: PauseVerdict? = null

    val isPaused: Boolean get() = verdict?.paused == true

    val pauseReason: PauseReason? get() = verdict?.reason

    fun refresh() {
        val next = evaluatePause(readSignals())
        if (next == verdict) return
        verdict = next
        applyFeedPaused(next.paused)
        publishPaused(next.paused)
        onPausedChanged()
    }

    /** The owning listener is going away: publish not-paused so UI truth resets. */
    fun reset() {
        verdict = null
        publishPaused(false)
    }
}
