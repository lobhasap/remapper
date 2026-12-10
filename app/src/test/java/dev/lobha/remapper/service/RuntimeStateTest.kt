package dev.lobha.remapper.service

import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeStateTest {

    @Test
    fun instancesAreIndependent() {
        val a = RuntimeState()
        val b = RuntimeState()

        a.publishTrigger(TriggerIdentity.Fired(Trigger.KEY_DOUBLE))

        assertEquals("Double press", a.lastTrigger.value)
        assertEquals("", b.lastTrigger.value)
        assertTrue(b.recentTriggers.value.isEmpty())
    }

    @Test
    fun recentTriggersAreNewestFirstAndCappedAtFour() {
        val state = RuntimeState()
        val cycle = Trigger.entries.toTypedArray()
        repeat(6) { state.publishTrigger(TriggerIdentity.Fired(cycle[it % cycle.size])) }

        val recent = state.recentTriggers.value
        assertEquals(4, recent.size)
        assertEquals(TriggerIdentity.Fired(cycle[5]), recent.first().identity)
    }

    @Test
    fun gestureStatusDerivesFromInstanceFacts() {
        val state = RuntimeState()
        assertEquals(GestureStatus.OFF, state.gestureStatus(enabled = false))
        assertEquals(GestureStatus.STARTING, state.gestureStatus(enabled = true))

        state.setGesturesRunning(true)
        assertEquals(GestureStatus.LISTENING, state.gestureStatus(enabled = true))

        state.setGesturesPaused(true)
        assertEquals(GestureStatus.PAUSED, state.gestureStatus(enabled = true))
    }

    @Test
    fun practiceActiveTogglesIndependently() {
        val state = RuntimeState()
        assertFalse(state.practiceActive.value)

        state.setPracticeActive(true)
        assertTrue(state.practiceActive.value)

        state.setPracticeActive(false)
        assertFalse(state.practiceActive.value)
    }
}
