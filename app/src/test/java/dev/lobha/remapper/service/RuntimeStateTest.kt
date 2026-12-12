package dev.lobha.remapper.service

import dev.lobha.remapper.KeyInfo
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
    fun keyEventIsPublished() {
        val state = RuntimeState()
        val info = KeyInfo(scanCode = 250, keyCode = 0, deviceId = 2, action = 0, at = 1234L)
        state.publishKey(info)
        assertEquals(info, state.lastKey.value)
    }

    @Test
    fun gesturesPausedIsPublished() {
        val state = RuntimeState()
        state.setGesturesPaused(true)
        assertTrue(state.gesturesPaused.value)

        state.setGesturesPaused(false)
        assertFalse(state.gesturesPaused.value)
    }

    @Test
    fun cameraShutterIdentityPublishesItsLabel() {
        val state = RuntimeState()
        state.publishTrigger(TriggerIdentity.CameraShutter)

        assertEquals("Camera shutter", state.lastTrigger.value)
        assertEquals(
            TriggerIdentity.CameraShutter,
            state.recentTriggers.value.first().identity,
        )
    }
}
