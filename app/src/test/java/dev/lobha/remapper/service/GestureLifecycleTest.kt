package dev.lobha.remapper.service

import org.junit.Assert.assertEquals
import org.junit.Test

class GestureLifecycleTest {

    @Test
    fun startsWhenEnabledButNotRunning() {
        assertEquals(GestureStep.START, gestureStep(enabled = true, running = false))
    }

    @Test
    fun stopsWhenDisabledButRunning() {
        assertEquals(GestureStep.STOP, gestureStep(enabled = false, running = true))
    }

    @Test
    fun doesNothingWhenAlreadyMatching() {
        assertEquals(GestureStep.NONE, gestureStep(enabled = true, running = true))
        assertEquals(GestureStep.NONE, gestureStep(enabled = false, running = false))
    }
}
