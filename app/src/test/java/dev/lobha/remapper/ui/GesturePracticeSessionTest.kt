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
    fun chopWhileProximityNearCountsNothing() {
        val s = session()
        s.setProximityNear(true)
        s.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1000)
        s.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1200)
        assertEquals(0, s.count(Trigger.GESTURE_CHOP))

        s.setProximityNear(false)
        s.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 2000)
        assertEquals(
            Trigger.GESTURE_CHOP,
            s.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 2200),
        )
        assertEquals(1, s.count(Trigger.GESTURE_CHOP))
    }

    @Test
    fun twistIsDetectedAndCounted() {
        val s = session()
        assertNull(s.onGyroscope(floatArrayOf(0f, 5f, 0f), 1000))
        assertNull(s.onGyroscope(floatArrayOf(0f, -5f, 0f), 1200))
        assertEquals(
            Trigger.GESTURE_TWIST,
            s.onGyroscope(floatArrayOf(0f, 5f, 0f), 1400),
        )
        assertEquals(1, s.count(Trigger.GESTURE_TWIST))
    }

    @Test
    fun flipIsDetectedAndCounted() {
        val s = session()
        s.onAccelerometer(floatArrayOf(0f, 0f, 10f), 900, hasLinearSensor = true)
        var t = 1000L
        var detected: Trigger? = null
        while (t <= 2000) {
            s.onGyroscope(floatArrayOf(0.2f, 0f, 0f), t)
            detected = s.onAccelerometer(floatArrayOf(0f, 0f, -10f), t, hasLinearSensor = true)
            t += 100
        }
        assertEquals(Trigger.GESTURE_FLIP, detected)
        assertEquals(1, s.count(Trigger.GESTURE_FLIP))
    }

    @Test
    fun attemptSummaryReportsPeakYawAndOutcome() {
        val s = session()
        // Small twist with mixed axes fires at default sensitivity (3 swings).
        s.onGyroscope(floatArrayOf(0.5f, 2.2f, 0.5f), 1000)
        s.onGyroscope(floatArrayOf(-0.5f, -2.2f, 0.5f), 1300)
        assertEquals(
            Trigger.GESTURE_TWIST,
            s.onGyroscope(floatArrayOf(0.5f, 2.2f, 0.5f), 1600),
        )
        // Quiet sample after the attempt finalizes the summary.
        s.onGyroscope(floatArrayOf(0f, 0.1f, 0f), 2300)
        val summary = s.attemptSummary
        assertTrue(summary != null && summary.contains("peak yaw 2.2 rad/s"))
        assertTrue(summary!!.contains("fired"))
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
