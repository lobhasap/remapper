package dev.lobha.remapper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventsTest {

    @Test
    fun triggerIsPublished() {
        Events.publishTrigger("Double press")
        assertEquals("Double press", Events.lastTrigger.value)
    }

    @Test
    fun keyEventIsPublished() {
        val info = KeyInfo(scanCode = 250, keyCode = 0, deviceId = 2, action = 0, at = 1234L)
        Events.publishKey(info)
        assertEquals(info, Events.lastKey.value)
    }

    @Test
    fun recentTriggersAreNewestFirstAndCapped() {
        repeat(6) { Events.publishTrigger("T$it") }

        val recent = Events.recentTriggers.value
        assertEquals(4, recent.size)
        assertEquals("T5", recent.first().label)
        assertEquals("T2", recent.last().label)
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
    fun readerInterfaceExposesTheSameFlows() {
        val reader: EventReader = Events
        Events.publishTrigger("Long press")
        Events.setGesturesRunning(true)
        Events.setGesturesPaused(true)

        assertEquals("Long press", reader.lastTrigger.value)
        assertTrue(reader.gesturesRunning.value)
        assertTrue(reader.gesturesPaused.value)
    }
}
