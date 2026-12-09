package dev.lobha.remapper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventsTest {

    @Test
    fun triggerIsPublished() {
        Events.publishTrigger(TriggerIdentity.Fired(Trigger.KEY_DOUBLE))
        assertEquals("Double press", Events.lastTrigger.value)
        assertEquals(
            TriggerIdentity.Fired(Trigger.KEY_DOUBLE),
            Events.recentTriggers.value.first().identity,
        )
    }

    @Test
    fun keyEventIsPublished() {
        val info = KeyInfo(scanCode = 250, keyCode = 0, deviceId = 2, action = 0, at = 1234L)
        Events.publishKey(info)
        assertEquals(info, Events.lastKey.value)
    }

    @Test
    fun recentTriggersAreNewestFirstAndCapped() {
        val cycle = Trigger.entries
        repeat(6) { Events.publishTrigger(TriggerIdentity.Fired(cycle[it % cycle.size])) }

        val recent = Events.recentTriggers.value
        assertEquals(4, recent.size)
        assertEquals("Twist", recent.first().label)
        assertEquals("Triple press", recent.last().label)
    }

    @Test
    fun gesturesRunningIsPublished() {
        Events.setGesturesRunning(true)
        assertTrue(Events.gesturesRunning.value)

        Events.setGesturesRunning(false)
        assertFalse(Events.gesturesRunning.value)
    }

    @Test
    fun gesturesPausedIsPublished() {
        Events.setGesturesPaused(true)
        assertTrue(Events.gesturesPaused.value)

        Events.setGesturesPaused(false)
        assertFalse(Events.gesturesPaused.value)
    }

    @Test
    fun cameraShutterIdentityPublishesItsLabel() {
        Events.publishTrigger(TriggerIdentity.CameraShutter)

        assertEquals("Camera shutter", Events.lastTrigger.value)
        assertEquals(
            TriggerIdentity.CameraShutter,
            Events.recentTriggers.value.first().identity,
        )
    }
}
