package dev.lobha.remapper.service

import dev.lobha.remapper.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturePauseTest {

    private fun settings(
        batteryGuard: Boolean = false,
        ignoreGesturesWhenLocked: Boolean = false,
    ) = Settings.defaults().copy(
        batteryGuard = batteryGuard,
        batteryGuardPercent = 20,
        batteryGuardSaver = true,
        ignoreGesturesWhenLocked = ignoreGesturesWhenLocked,
    )

    private fun signals(
        settings: Settings = settings(),
        locked: Boolean = false,
        level: Int = 80,
        saver: Boolean = false,
    ) = GuardSignals(settings, locked, level, saver)

    @Test
    fun batteryGuardPausesAtOrBelowLimit() {
        val guarded = settings(batteryGuard = true)
        assertEquals(
            PauseVerdict(true, PauseReason.BATTERY),
            evaluatePause(signals(guarded, level = 20)),
        )
        assertEquals(
            PauseVerdict(true, PauseReason.BATTERY),
            evaluatePause(signals(guarded, level = 10)),
        )
        assertEquals(
            PauseVerdict(false, null),
            evaluatePause(signals(guarded, level = 21)),
        )
    }

    @Test
    fun batterySaverPausesWhenLinked() {
        val guarded = settings(batteryGuard = true)
        assertEquals(
            PauseVerdict(true, PauseReason.BATTERY),
            evaluatePause(signals(guarded, level = 90, saver = true)),
        )
    }

    @Test
    fun lockGuardPausesOnlyWhenEnabledAndLocked() {
        val guarded = settings(ignoreGesturesWhenLocked = true)
        assertEquals(
            PauseVerdict(true, PauseReason.LOCK),
            evaluatePause(signals(guarded, locked = true)),
        )
        assertEquals(
            PauseVerdict(false, null),
            evaluatePause(signals(guarded, locked = false)),
        )
        // Locked but the guard is off: not paused by this rule.
        assertEquals(
            PauseVerdict(false, null),
            evaluatePause(signals(settings(), locked = true)),
        )
    }

    @Test
    fun batteryReasonWinsWhenBothGuardsPause() {
        val guarded = settings(batteryGuard = true, ignoreGesturesWhenLocked = true)
        assertEquals(
            PauseVerdict(true, PauseReason.BATTERY),
            evaluatePause(signals(guarded, locked = true, level = 10)),
        )
    }

    @Test
    fun nothingPausesWhenGuardsOff() {
        assertEquals(PauseVerdict(false, null), evaluatePause(signals()))
    }

    private class Harness {
        var signals: GuardSignals = GuardSignals(Settings.defaults(), false, 80, false)
        val feedWrites = mutableListOf<Boolean>()
        val published = mutableListOf<Boolean>()
        var changes = 0
        val controller = GesturePauseController(
            readSignals = { signals },
            applyFeedPaused = { feedWrites += it },
            publishPaused = { published += it },
            onPausedChanged = { changes++ },
        )
    }

    @Test
    fun refreshPropagatesOncePerVerdictChange() {
        val h = Harness()

        h.controller.refresh()
        assertEquals(listOf(false), h.feedWrites)
        assertEquals(listOf(false), h.published)
        assertEquals(1, h.changes)
        assertFalse(h.controller.isPaused)
        assertNull(h.controller.pauseReason)

        // Unchanged verdict: no further writes.
        h.controller.refresh()
        assertEquals(1, h.feedWrites.size)
        assertEquals(1, h.published.size)
        assertEquals(1, h.changes)

        h.signals = h.signals.copy(
            settings = h.signals.settings.copy(batteryGuard = true, batteryGuardPercent = 20),
            levelPercent = 10,
        )
        h.controller.refresh()
        assertEquals(listOf(false, true), h.feedWrites)
        assertEquals(listOf(false, true), h.published)
        assertEquals(2, h.changes)
        assertTrue(h.controller.isPaused)
        assertEquals(PauseReason.BATTERY, h.controller.pauseReason)
    }

    @Test
    fun reasonChangeWhilePausedPropagatesAgain() {
        val h = Harness()
        h.controller.refresh()
        h.signals = h.signals.copy(
            settings = h.signals.settings.copy(batteryGuard = true, batteryGuardPercent = 20),
            levelPercent = 10,
        )
        h.controller.refresh()
        assertEquals(PauseReason.BATTERY, h.controller.pauseReason)

        // Battery recovers but the lock guard now pauses instead.
        h.signals = h.signals.copy(
            settings = h.signals.settings.copy(
                batteryGuard = true,
                batteryGuardPercent = 20,
                ignoreGesturesWhenLocked = true,
            ),
            levelPercent = 80,
            locked = true,
        )
        h.controller.refresh()

        assertEquals(PauseReason.LOCK, h.controller.pauseReason)
        assertTrue(h.controller.isPaused)
        assertEquals(listOf(false, true, true), h.feedWrites)
        assertEquals(3, h.changes)
    }

    @Test
    fun resetPublishesNotPaused() {
        val h = Harness()
        h.signals = h.signals.copy(
            settings = h.signals.settings.copy(batteryGuard = true, batteryGuardPercent = 20),
            levelPercent = 10,
        )
        h.controller.refresh()
        assertTrue(h.controller.isPaused)

        h.controller.reset()

        assertFalse(h.controller.isPaused)
        assertNull(h.controller.pauseReason)
        assertEquals(false, h.published.last())
    }
}
