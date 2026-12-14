package dev.lobha.remapper.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun guidanceShowsOnlyWhenEnabledAndOptimizable() {
        assertTrue(livenessGuidanceVisible(gesturesEnabled = true, ignoringBatteryOptimizations = false))
        assertFalse(livenessGuidanceVisible(gesturesEnabled = true, ignoringBatteryOptimizations = true))
        assertFalse(livenessGuidanceVisible(gesturesEnabled = false, ignoringBatteryOptimizations = false))
        assertFalse(livenessGuidanceVisible(gesturesEnabled = false, ignoringBatteryOptimizations = true))
    }

    @Test
    fun runStateIsPublishedForLifecycleAndUi() {
        AppRuntime.instance.setGesturesRunning(true)
        assertTrue(AppRuntime.instance.gesturesRunning.value)
        assertEquals(GestureStep.NONE, gestureStep(enabled = true, running = AppRuntime.instance.gesturesRunning.value))

        AppRuntime.instance.setGesturesRunning(false)
        assertFalse(AppRuntime.instance.gesturesRunning.value)
        assertEquals(GestureStep.START, gestureStep(enabled = true, running = AppRuntime.instance.gesturesRunning.value))
    }
}
