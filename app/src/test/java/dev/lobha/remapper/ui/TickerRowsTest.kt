package dev.lobha.remapper.ui

import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerEvent
import dev.lobha.remapper.TriggerIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TickerRowsTest {

    @Test
    fun tickerRowsTakeThreeWithFadeAndLabels() {
        val events = listOf(
            TriggerEvent(TriggerIdentity.Fired(Trigger.KEY_DOUBLE), at = 3000L),
            TriggerEvent(TriggerIdentity.Fired(Trigger.GESTURE_CHOP), at = 2000L),
            TriggerEvent(TriggerIdentity.CameraShutter, at = 1000L),
            TriggerEvent(TriggerIdentity.Fired(Trigger.GESTURE_TWIST), at = 500L),
        )

        val rows = tickerRows(events) { "t$it" }

        assertEquals(3, rows.size)
        assertEquals("Double press", rows[0].label)
        assertEquals("t3000", rows[0].timeText)
        assertEquals(0.85f, rows[0].alpha)
        assertEquals("Chop chop", rows[1].label)
        assertEquals(0.5f, rows[1].alpha)
        assertEquals("Camera shutter", rows[2].label)
        assertEquals(0.32f, rows[2].alpha)
    }

    @Test
    fun tickerRowsEmptyWhenNoEvents() {
        assertTrue(tickerRows(emptyList()) { "unused" }.isEmpty())
    }
}
