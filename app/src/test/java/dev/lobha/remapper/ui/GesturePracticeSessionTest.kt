package dev.lobha.remapper.ui

import dev.lobha.remapper.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturePracticeSessionTest {

    private fun session() = GesturePracticeSession(
        chopSensitivity = 1f,
        twistSensitivity = 1f,
    )

    @Test
    fun chopIsDetectedAndCounted() {
        val s = session()
        assertNull(s.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1000))
        assertEquals(
            Trigger.GESTURE_CHOP,
            s.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1200),
        )
        assertEquals(Trigger.GESTURE_CHOP, s.lastDetected)
        assertEquals(1, s.count(Trigger.GESTURE_CHOP))
        assertEquals(0, s.count(Trigger.GESTURE_TWIST))
    }

    @Test
    fun twistIsDetectedAndCounted() {
        val s = session()
        assertNull(s.onGyroscope(floatArrayOf(0f, 5f, 0f), 1000))
        assertEquals(
            Trigger.GESTURE_TWIST,
            s.onGyroscope(floatArrayOf(0f, -5f, 0f), 1200),
        )
        assertEquals(1, s.count(Trigger.GESTURE_TWIST))
    }

    @Test
    fun flipIsDetectedAndCounted() {
        val s = session()
        s.onAccelerometer(floatArrayOf(0f, 0f, 10f), 900, hasLinearSensor = true)
        s.onAccelerometer(floatArrayOf(0f, 0f, -10f), 1000, hasLinearSensor = true)
        s.onAccelerometer(floatArrayOf(0f, 0f, -10f), 1400, hasLinearSensor = true)
        assertEquals(
            Trigger.GESTURE_FLIP,
            s.onAccelerometer(floatArrayOf(0f, 0f, -10f), 1500, hasLinearSensor = true),
        )
        assertEquals(1, s.count(Trigger.GESTURE_FLIP))
    }

    @Test
    fun undetectedMovementCountsNothing() {
        val s = session()
        assertNull(s.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1000))
        assertNull(s.lastDetected)
        assertTrue(s.counts.isEmpty())
    }

    @Test
    fun repeatedEpisodesAccumulate() {
        val s = session()
        s.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1000)
        s.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1200)
        s.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 3000)
        assertEquals(
            Trigger.GESTURE_CHOP,
            s.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 3200),
        )
        assertEquals(2, s.count(Trigger.GESTURE_CHOP))
    }
}
