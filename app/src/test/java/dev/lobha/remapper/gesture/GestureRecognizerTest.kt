package dev.lobha.remapper.gesture

import dev.lobha.remapper.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GestureRecognizerTest {

    private fun recognizer() = GestureRecognizer()

    // ------------------------------------------------------------------ chop

    @Test
    fun chopNeedsTwoPeaks() {
        val r = recognizer()
        assertNull(r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1000))
        assertEquals(
            Trigger.GESTURE_CHOP,
            r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1200),
        )
    }

    @Test
    fun peaksOutsideTheWindowDoNotCount() {
        val r = recognizer()
        assertNull(r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1000))
        // 800 ms later the first peak is stale, so this only starts a new count.
        assertNull(r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1800))
    }

    @Test
    fun rawAccelerometerWorksWithoutALinearSensor() {
        val r = recognizer()
        // First sample seeds the gravity filter (constant gravity is not motion),
        // then a strong shake forth and back reads as two peaks.
        assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, 29.8f), 1000, hasLinearSensor = false))
        assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, 60f), 1200, hasLinearSensor = false))
        assertEquals(
            Trigger.GESTURE_CHOP,
            r.onAccelerometer(floatArrayOf(0f, 0f, 5f), 1400, hasLinearSensor = false),
        )
    }

    // ------------------------------------------------------------------ twist

    @Test
    fun twistNeedsAlternatingSwings() {
        val r = recognizer()
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1000))
        assertEquals(Trigger.GESTURE_TWIST, r.onGyroscope(floatArrayOf(0f, -5f, 0f), 1200))
    }

    @Test
    fun sameDirectionSwingsDoNotCount() {
        val r = recognizer()
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1000))
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1200))
    }

    @Test
    fun twistIgnoresPitchAndRoll() {
        val r = recognizer()
        assertNull(r.onGyroscope(floatArrayOf(6f, 1f, 0f), 1000))
        assertNull(r.onGyroscope(floatArrayOf(-6f, 1f, 0f), 1200))
    }

    // ------------------------------------------------------------------ flip

    @Test
    fun flipNeedsTheHold() {
        val r = recognizer()
        // Face up first: flip arms only after a face-up reading.
        assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, 10f), 900, hasLinearSensor = true))
        assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, -10f), 1000, hasLinearSensor = true))
        assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, -10f), 1400, hasLinearSensor = true))
        assertEquals(
            Trigger.GESTURE_FLIP,
            r.onAccelerometer(floatArrayOf(0f, 0f, -10f), 1500, hasLinearSensor = true),
        )
    }

    @Test
    fun flipDoesNotFireWhenStartingFaceDown() {
        val r = recognizer()
        // Sensors (re)starting while already face down must never fire.
        assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, -10f), 1000, hasLinearSensor = true))
        assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, -10f), 2000, hasLinearSensor = true))
        assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, -10f), 3000, hasLinearSensor = true))
    }

    @Test
    fun flipRearmsWhenTurnedOver() {
        val r = recognizer()
        r.onAccelerometer(floatArrayOf(0f, 0f, 10f), 900, hasLinearSensor = true)
        r.onAccelerometer(floatArrayOf(0f, 0f, -10f), 1000, hasLinearSensor = true)
        assertEquals(
            Trigger.GESTURE_FLIP,
            r.onAccelerometer(floatArrayOf(0f, 0f, -10f), 1500, hasLinearSensor = true),
        )

        r.onAccelerometer(floatArrayOf(0f, 0f, 5f), 1600, hasLinearSensor = true)
        r.onAccelerometer(floatArrayOf(0f, 0f, -10f), 2000, hasLinearSensor = true)
        assertEquals(
            Trigger.GESTURE_FLIP,
            r.onAccelerometer(floatArrayOf(0f, 0f, -10f), 2500, hasLinearSensor = true),
        )
    }

    // ------------------------------------------------------------ cross-gating

    @Test
    fun rotationSuppressesChop() {
        val r = recognizer()
        r.onGyroscope(floatArrayOf(0f, 6f, 0f), 1000)

        // Both peaks land inside the 220 ms rotation hold.
        assertNull(r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1050))
        assertNull(r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1150))
    }

    @Test
    fun linearAccelerationSuppressesTwist() {
        val r = recognizer()
        r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1000)

        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1100))
        assertNull(r.onGyroscope(floatArrayOf(0f, -5f, 0f), 1300))

        // Once the phone is still again, a twist counts.
        r.onLinearAcceleration(floatArrayOf(1f, 0f, 0f), 1400)
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1500))
        assertEquals(Trigger.GESTURE_TWIST, r.onGyroscope(floatArrayOf(0f, -5f, 0f), 1700))
    }

    // ------------------------------------------------------------- arbitration

    @Test
    fun oneEpisodeFiresOneTrigger() {
        val r = recognizer()
        r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1000)
        assertEquals(
            Trigger.GESTURE_CHOP,
            r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1200),
        )

        // A twist right after is the same motion episode.
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1250))
        assertNull(r.onGyroscope(floatArrayOf(0f, -5f, 0f), 1450))

        // Once the phone is still and the episode is over, a fresh twist fires.
        r.onLinearAcceleration(floatArrayOf(1f, 0f, 0f), 2600)
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 2700))
        assertEquals(Trigger.GESTURE_TWIST, r.onGyroscope(floatArrayOf(0f, -5f, 0f), 2900))
    }

    // ------------------------------------------------------------- sensitivity

    @Test
    fun sensitivityIsClamped() {
        val r = recognizer()
        r.chopSensitivity = 10f
        assertEquals(1.8f, r.chopSensitivity, 0f)
        r.twistSensitivity = 0.01f
        assertEquals(0.6f, r.twistSensitivity, 0f)
    }

    @Test
    fun higherSensitivityLowersTheThreshold() {
        val plain = recognizer()
        assertNull(plain.onLinearAcceleration(floatArrayOf(10f, 0f, 0f), 1000))
        assertNull(plain.onLinearAcceleration(floatArrayOf(10f, 0f, 0f), 1200))

        val sensitive = recognizer()
        sensitive.chopSensitivity = 1.8f
        assertNull(sensitive.onLinearAcceleration(floatArrayOf(10f, 0f, 0f), 1000))
        assertEquals(
            Trigger.GESTURE_CHOP,
            sensitive.onLinearAcceleration(floatArrayOf(10f, 0f, 0f), 1200),
        )
    }
}
