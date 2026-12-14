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
    fun chopSuppressedWhileProximityNear() {
        val r = recognizer()
        // Covered (pocket): walking peaks must never become a chop.
        r.setProximityNear(true)
        assertNull(r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1000))
        assertNull(r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1200))

        // Uncovered again: a fresh double chop fires.
        r.setProximityNear(false)
        assertNull(r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 2000))
        assertEquals(
            Trigger.GESTURE_CHOP,
            r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 2200),
        )
    }

    @Test
    fun proximityNearDiscardsHalfCountedChop() {
        val r = recognizer()
        assertNull(r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1000))

        r.setProximityNear(true)
        r.setProximityNear(false)

        // The pre-cover peak was discarded: one more peak is not a pair.
        assertNull(r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1200))
        assertEquals(
            Trigger.GESTURE_CHOP,
            r.onLinearAcceleration(floatArrayOf(20f, 0f, 0f), 1400),
        )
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
    fun twistNeedsThreeAlternatingSwings() {
        val r = recognizer()
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1000))
        assertNull(r.onGyroscope(floatArrayOf(0f, -5f, 0f), 1200))
        assertEquals(Trigger.GESTURE_TWIST, r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1400))
    }

    @Test
    fun flipPairDoesNotFireTwist() {
        val r = recognizer()
        // Flip-over-and-back: exactly two alternating swings, never a twist.
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1000))
        assertNull(r.onGyroscope(floatArrayOf(0f, -5f, 0f), 1300))
        // A deliberate rapid triple twist fires on the third swing.
        assertEquals(Trigger.GESTURE_TWIST, r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1600))
    }

    @Test
    fun slowThirdSwingOutsideWindowDoesNotFire() {
        val r = recognizer()
        // Two swings, then a pause longer than the swing window: the partial
        // count expires (a flip over-and-back plus a late settle wobble must
        // not chain into a twist).
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1000))
        assertNull(r.onGyroscope(floatArrayOf(0f, -5f, 0f), 1250))
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1700))
        // A fresh rapid triple still fires.
        assertNull(r.onGyroscope(floatArrayOf(0f, -5f, 0f), 1900))
        assertEquals(Trigger.GESTURE_TWIST, r.onGyroscope(floatArrayOf(0f, 5f, 0f), 2100))
    }

    @Test
    fun pairAcrossFlipTransitDoesNotFire() {
        val r = recognizer()
        // Face-up: first swing counts.
        r.onAccelerometer(floatArrayOf(0f, 0f, 10f), 900, hasLinearSensor = true)
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1000))
        // Sideways flip-over reaches only ~120 degrees (z=-4): the return
        // swing across the transit is only the second swing, never a twist.
        r.onAccelerometer(floatArrayOf(0f, 0f, -4f), 1100, hasLinearSensor = true)
        assertNull(r.onGyroscope(floatArrayOf(0f, -5f, 0f), 1200))
        // Back face-up and settled: a fresh rapid triple works normally.
        r.onAccelerometer(floatArrayOf(0f, 0f, 2f), 2300, hasLinearSensor = true)
        assertNull(r.onGyroscope(floatArrayOf(0f, -5f, 0f), 2400))
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 2600))
        assertEquals(
            Trigger.GESTURE_TWIST,
            r.onGyroscope(floatArrayOf(0f, -5f, 0f), 2800),
        )
    }

    @Test
    fun gentleTwistStillFires() {
        // A smaller wrist twist (1.3 rad/s yaw with some pitch/roll mixed in)
        // still counts as rapid alternating swings at default sensitivity.
        val r = recognizer()
        assertNull(r.onGyroscope(floatArrayOf(0.5f, 1.3f, 0.5f), 1000))
        assertNull(r.onGyroscope(floatArrayOf(-0.5f, -1.3f, 0.5f), 1300))
        assertEquals(
            Trigger.GESTURE_TWIST,
            r.onGyroscope(floatArrayOf(0.5f, 1.3f, 0.5f), 1600),
        )
    }

    @Test
    fun twistToleratesMixedAxesAndLinearJolt() {
        val r = recognizer()
        // Wrist-twist reality: yaw with pitch/roll mixed in, plus a linear
        // jolt under the chop threshold. Still counts as a twist.
        r.onLinearAcceleration(floatArrayOf(16f, 0f, 0f), 900)
        assertNull(r.onGyroscope(floatArrayOf(2.5f, 2f, 1f), 1000))
        assertNull(r.onGyroscope(floatArrayOf(-2.5f, -2f, 1f), 1300))
        assertEquals(
            Trigger.GESTURE_TWIST,
            r.onGyroscope(floatArrayOf(2.5f, 2f, 1f), 1600),
        )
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
        // Face up first: flip arms only after a face-up reading. Then a
        // continuous face-down stream (sensor-rate samples) with slight hand
        // movement fires at 1 s.
        assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, 10f), 900, hasLinearSensor = true))
        var fired: Trigger? = null
        var t = 1000L
        while (t <= 2000) {
            r.onGyroscope(floatArrayOf(0.2f, 0f, 0f), t)
            val result = r.onAccelerometer(floatArrayOf(0f, 0f, -10f), t, hasLinearSensor = true)
            if (t < 2000) assertNull(result) else fired = result
            t += 100
        }
        assertEquals(Trigger.GESTURE_FLIP, fired)
    }

    @Test
    fun stillFaceDownOnSurfaceNeverFiresEvenWhenTapped() {
        val r = recognizer()
        // Armed face-up, then laid face-down and left perfectly still
        // (constant accel, no gyro): the placement movement ages out of the
        // movement window, so no fire — however long it stays there.
        r.onAccelerometer(floatArrayOf(0f, 0f, 10f), 900, hasLinearSensor = true)
        var t = 1000L
        while (t <= 6000) {
            assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, -10f), t, hasLinearSensor = true))
            t += 100
        }
        // Tapping the resting phone after 5 s starts a fresh bout of
        // movement that has not been sustained: still no fire.
        r.onGyroscope(floatArrayOf(3f, 0f, 0f), 6050)
        assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, -10f), 6100, hasLinearSensor = true))
        assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, -10f), 6500, hasLinearSensor = true))
        // Picking it up and holding it with sustained slight movement fires
        // once the handling bout itself has been sustained.
        var fired: Trigger? = null
        var tf = 6600L
        while (tf <= 7600) {
            r.onGyroscope(floatArrayOf(0.2f, 0f, 0f), tf)
            val result = r.onAccelerometer(floatArrayOf(0f, 0f, -10f), tf, hasLinearSensor = true)
            if (result != null && fired == null) fired = result
            tf += 100
        }
        assertEquals(Trigger.GESTURE_FLIP, fired)
    }

    @Test
    fun quickFlipDoesNotFire() {
        val r = recognizer()
        // Face up (armed), a brisk flip face-down and straight back up:
        // sub-threshold for only ~300 ms, never reaching the 1 s hold.
        r.onAccelerometer(floatArrayOf(0f, 0f, 10f), 900, hasLinearSensor = true)
        var t = 1000L
        repeat(15) {
            assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, -10f), t, hasLinearSensor = true))
            t += 20
        }
        assertNull(r.onAccelerometer(floatArrayOf(0f, 0f, 10f), t, hasLinearSensor = true))
        // A later genuine in-hand hold still fires (continuous samples with
        // slight hand movement, 1 s hold).
        var fired: Trigger? = null
        var ft = t + 100
        while (ft <= t + 1200) {
            r.onGyroscope(floatArrayOf(0.2f, 0f, 0f), ft)
            val result = r.onAccelerometer(floatArrayOf(0f, 0f, -10f), ft, hasLinearSensor = true)
            if (ft < t + 1100) assertNull(result)
            if (result != null && fired == null) fired = result
            ft += 100
        }
        assertEquals(Trigger.GESTURE_FLIP, fired)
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
    fun flipCompletesUnderBatchedAccelDelivery() {
        val r = recognizer()
        // Face up (armed), handling starts during the rotation...
        r.onAccelerometer(floatArrayOf(0f, 0f, 10f), 900, hasLinearSensor = true)
        r.onGyroscope(floatArrayOf(0.2f, 0f, 0f), 950)
        // ...then face-down accel arrives in 400 ms batches (NORMAL rate
        // plus report latency on aggressive OEMs) while the gyro keeps
        // reporting slight hand movement. The hold must not restart on
        // every batch: it completes once the 1 s hold + sustained bout
        // are satisfied, at the 2200 sample.
        var fired: Trigger? = null
        var t = 1000L
        while (t <= 2200) {
            var gt = t - 300
            while (gt < t) {
                r.onGyroscope(floatArrayOf(0.2f, 0f, 0f), gt)
                gt += 100
            }
            r.onGyroscope(floatArrayOf(0.2f, 0f, 0f), t)
            val result = r.onAccelerometer(floatArrayOf(0f, 0f, -10f), t, hasLinearSensor = true)
            if (t < 2200) assertNull("no fire at $t", result) else fired = result
            t += 400
        }
        assertEquals(Trigger.GESTURE_FLIP, fired)
    }

    @Test
    fun flipRearmsWhenTurnedOver() {
        val r = recognizer()
        r.onAccelerometer(floatArrayOf(0f, 0f, 10f), 900, hasLinearSensor = true)
        var fired: Trigger? = null
        var t = 1000L
        while (t <= 2000) {
            r.onGyroscope(floatArrayOf(0.2f, 0f, 0f), t)
            val result = r.onAccelerometer(floatArrayOf(0f, 0f, -10f), t, hasLinearSensor = true)
            if (t < 2000) assertNull(result) else fired = result
            t += 100
        }
        assertEquals(Trigger.GESTURE_FLIP, fired)

        r.onAccelerometer(floatArrayOf(0f, 0f, 5f), 2100, hasLinearSensor = true)
        fired = null
        t = 2200
        while (t <= 3200) {
            r.onGyroscope(floatArrayOf(0.2f, 0f, 0f), t)
            val result = r.onAccelerometer(floatArrayOf(0f, 0f, -10f), t, hasLinearSensor = true)
            if (t < 3200) assertNull(result) else fired = result
            t += 100
        }
        assertEquals(Trigger.GESTURE_FLIP, fired)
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
        r.onLinearAcceleration(floatArrayOf(50f, 0f, 0f), 1000)

        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1100))
        assertNull(r.onGyroscope(floatArrayOf(0f, -5f, 0f), 1300))

        // Once the phone is still again, a twist counts.
        r.onLinearAcceleration(floatArrayOf(1f, 0f, 0f), 1400)
        assertNull(r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1500))
        assertNull(r.onGyroscope(floatArrayOf(0f, -5f, 0f), 1700))
        assertEquals(Trigger.GESTURE_TWIST, r.onGyroscope(floatArrayOf(0f, 5f, 0f), 1900))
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
        assertNull(r.onGyroscope(floatArrayOf(0f, -5f, 0f), 2900))
        assertEquals(Trigger.GESTURE_TWIST, r.onGyroscope(floatArrayOf(0f, 5f, 0f), 3100))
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
