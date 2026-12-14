package dev.lobha.remapper.service

import dev.lobha.remapper.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognizerHostTest {

    private class Harness(chopSensitivity: Float = 1f, twistSensitivity: Float = 1f) {
        val host = RecognizerHost().apply { setSensitivities(chopSensitivity, twistSensitivity) }
        val fired = mutableListOf<Trigger>()
        val samples = mutableListOf<Triple<Long, Float?, Float?>>()

        init {
            host.onTrigger = { fired += it }
            host.onSample = { atMs, linear, yaw -> samples += Triple(atMs, linear, yaw) }
        }

        fun linear(x: Float, at: Long) = host.onLinearAcceleration(floatArrayOf(x, 0f, 0f), at)
        fun gyro(y: Float, at: Long, x: Float = 0f, z: Float = 0f) =
            host.onGyroscope(floatArrayOf(x, y, z), at)
    }

    @Test
    fun chopIsDetectedViaFireTap() {
        val h = Harness()
        h.linear(20f, 1000)
        assertTrue(h.fired.isEmpty())
        h.linear(20f, 1200)
        assertEquals(listOf(Trigger.GESTURE_CHOP), h.fired)
    }

    @Test
    fun chopWhileProximityNearFiresNothing() {
        val h = Harness()
        h.host.onProximity(true)
        h.linear(20f, 1000)
        h.linear(20f, 1200)
        assertTrue(h.fired.isEmpty())

        h.host.onProximity(false)
        h.linear(20f, 2000)
        h.linear(20f, 2200)
        assertEquals(listOf(Trigger.GESTURE_CHOP), h.fired)
    }

    @Test
    fun twistIsDetectedViaFireTap() {
        val h = Harness()
        h.gyro(5f, 1000)
        h.gyro(-5f, 1200)
        assertTrue(h.fired.isEmpty())
        h.gyro(5f, 1400)
        assertEquals(listOf(Trigger.GESTURE_TWIST), h.fired)
    }

    @Test
    fun flipIsDetectedViaFireTap() {
        val h = Harness()
        h.host.onAccelerometer(floatArrayOf(0f, 0f, 10f), 900, hasLinearSensor = true)
        var t = 1000L
        while (t <= 2000) {
            h.host.onGyroscope(floatArrayOf(0.2f, 0f, 0f), t)
            h.host.onAccelerometer(floatArrayOf(0f, 0f, -10f), t, hasLinearSensor = true)
            t += 100
        }
        assertEquals(listOf(Trigger.GESTURE_FLIP), h.fired)
    }

    @Test
    fun attemptSummaryReportsPeakYawAndOutcome() {
        val h = Harness()
        // Small twist with mixed axes fires at default sensitivity (3 swings).
        h.gyro(2.2f, 1000, x = 0.5f, z = 0.5f)
        h.gyro(-2.2f, 1300, x = -0.5f, z = 0.5f)
        h.gyro(2.2f, 1600, x = 0.5f, z = 0.5f)
        assertEquals(listOf(Trigger.GESTURE_TWIST), h.fired)
        // Quiet sample after the detector window finalizes the summary.
        h.gyro(0.1f, 2300)
        val summary = h.host.attemptSummary
        assertTrue(summary != null && summary.contains("peak yaw 2.2 rad/s"))
        assertTrue(summary!!.contains("fired"))
    }

    @Test
    fun attemptActivationFollowsDetectorThreshold() {
        val h = Harness()
        // 1.0 rad/s is above the old diagnostic's 0.8 magic activation but
        // below the detector's real 1.25/sensitivity threshold at 1.0:
        // it must not start (or summarize) an attempt.
        h.gyro(1.0f, 1000)
        h.gyro(1.0f, 1200)
        h.gyro(0f, 3000)
        assertNull(h.host.attemptSummary)

        // At sensitivity 2.0 the detector threshold is 0.625, so the same
        // 1.0 rad/s motion is a real attempt.
        val sensitive = Harness(twistSensitivity = 2f)
        sensitive.gyro(1.0f, 1000)
        sensitive.gyro(0f, 3000)
        val summary = sensitive.host.attemptSummary
        assertTrue(summary != null && summary.contains("peak yaw 1.0 rad/s"))
        assertTrue(summary!!.contains("no fire"))
    }

    @Test
    fun sampleTapReportsMagnitudesPerSensorKind() {
        val h = Harness()
        h.linear(20f, 1000)
        h.gyro(-3f, 1100)
        // Raw accel without a linear sensor reports the gravity-removed
        // fallback magnitude, computed once in the host.
        h.host.onAccelerometer(floatArrayOf(0f, 0f, 19.6f), 1200, hasLinearSensor = false)

        assertEquals(Triple(1000L, 20f, null), h.samples[0])
        assertEquals(Triple(1100L, null, 3f), h.samples[1])
        assertEquals(1200L, h.samples[2].first)
        assertTrue(kotlin.math.abs((h.samples[2].second ?: -1f) - 9.8f) < 0.01f)
        assertEquals(null, h.samples[2].third)
    }

    @Test
    fun undetectedMovementFiresNothing() {
        val h = Harness()
        h.linear(20f, 1000)
        assertTrue(h.fired.isEmpty())
    }

    @Test
    fun repeatedEpisodesAccumulate() {
        val h = Harness()
        h.linear(20f, 1000)
        h.linear(20f, 1200)
        h.linear(20f, 3000)
        assertEquals(1, h.fired.size)
        h.linear(20f, 3200)
        assertEquals(listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_CHOP), h.fired)
    }
}
