package dev.lobha.remapper.gesture

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Motorola-style "chop chop": two sharp linear-acceleration peaks in quick
 * succession. Works on raw accelerometer input too, by high-pass filtering gravity.
 *
 * A twist rotates the wrist around the phone's long axis; a chop throws the phone
 * forward and back. Recent rotation around that twist axis therefore cancels a chop.
 */
class ChopDetector {

    var sensitivity: Float = 1f

    /** High-passed acceleration magnitude of the last sample. */
    var lastMagnitude: Float = 0f
        private set

    private val gravity = FloatArray(3)
    private var gravitySeeded = false
    private var lastPeakAt = 0L
    private var firstPeakAt = 0L
    private var peaks = 0
    private var cooldownUntil = 0L

    fun onLinear(values: FloatArray, now: Long, rotating: Boolean): Boolean {
        lastMagnitude = magnitudeOf(values)
        if (rotating) {
            reset()
            return false
        }
        return evaluate(lastMagnitude, now)
    }

    fun onRawAccel(values: FloatArray, now: Long, rotating: Boolean): Boolean {
        if (!gravitySeeded) {
            // Seed from the first sample so constant gravity reads as no motion,
            // instead of ~9.8 m/s² of fake linear acceleration.
            values.copyInto(gravity)
            gravitySeeded = true
            lastMagnitude = 0f
            return evaluate(lastMagnitude, now)
        }
        var magnitudeSquared = 0f
        for (axis in 0..2) {
            gravity[axis] = ALPHA * gravity[axis] + (1 - ALPHA) * values[axis]
            val linear = values[axis] - gravity[axis]
            magnitudeSquared += linear * linear
        }
        lastMagnitude = sqrt(magnitudeSquared)
        if (rotating) {
            reset()
            return false
        }
        return evaluate(lastMagnitude, now)
    }

    fun reset() {
        peaks = 0
        firstPeakAt = 0L
    }

    private fun evaluate(magnitude: Float, now: Long): Boolean {
        if (now < cooldownUntil) return false
        val threshold = BASE_THRESHOLD / sensitivity
        if (magnitude < threshold) return false
        if (now - lastPeakAt < REFRACTORY_MS) return false

        lastPeakAt = now
        if (now - firstPeakAt > WINDOW_MS) peaks = 0
        peaks++
        if (peaks == 1) firstPeakAt = now

        if (peaks >= REQUIRED_PEAKS) {
            peaks = 0
            cooldownUntil = now + COOLDOWN_MS
            return true
        }
        return false
    }

    private companion object {
        const val ALPHA = 0.82f
        const val BASE_THRESHOLD = 14.5f
        const val REFRACTORY_MS = 100L
        const val WINDOW_MS = 720L
        const val REQUIRED_PEAKS = 2
        const val COOLDOWN_MS = 1200L
    }
}

/**
 * Motorola-style "twist to camera": two alternating yaw swings. Gyroscope Y is the
 * long axis of the phone, which is what a wrist twist rotates around.
 *
 * Twisting moves the wrist without throwing the phone through the air, so a high
 * linear acceleration means this is really a chop: reset instead of counting it.
 */
class TwistDetector {

    var sensitivity: Float = 1f

    private var lastSign = 0
    private var lastPeakAt = 0L
    private var swings = 0
    private var cooldownUntil = 0L

    fun onGyro(values: FloatArray, now: Long, linearMagnitude: Float): Boolean {
        if (now < cooldownUntil) return false
        if (linearMagnitude > MAX_LINEAR) {
            // A shake, not a twist: forget the half-finished gesture.
            reset()
            return false
        }

        val x = abs(values[0])
        val y = abs(values[1])
        val z = abs(values[2])

        // Only count rotation that is clearly around the long axis; pitch and roll
        // belong to other motions (including a chop).
        if (y < AXIS_DOMINANCE * max(x, z)) return false
        if (y < BASE_THRESHOLD / sensitivity) return false
        if (now - lastPeakAt < REFRACTORY_MS) return false

        if (now - lastPeakAt > WINDOW_MS) {
            swings = 0
            lastSign = 0
        }
        lastPeakAt = now

        val sign = if (values[1] > 0) 1 else -1
        if (swings == 0) {
            swings = 1
            lastSign = sign
            return false
        }
        if (sign == lastSign) return false

        swings++
        lastSign = sign
        if (swings >= REQUIRED_SWINGS) {
            swings = 0
            lastSign = 0
            cooldownUntil = now + COOLDOWN_MS
            return true
        }
        return false
    }

    fun reset() {
        swings = 0
        lastSign = 0
        lastPeakAt = 0L
    }

    private companion object {
        const val BASE_THRESHOLD = 1.9f
        const val AXIS_DOMINANCE = 0.85f
        const val MAX_LINEAR = 14.0f
        const val REFRACTORY_MS = 110L
        const val WINDOW_MS = 900L
        const val REQUIRED_SWINGS = 2
        const val COOLDOWN_MS = 1200L
    }
}

/**
 * Flip the phone face down and keep it there for about a second. Fires once
 * per flip; re-arms when the phone is turned back over. A quick flip-over
 * (under the hold time) never fires.
 */
class FlipDetector {

    private var faceDownSince = 0L
    private var lastBelowAt = 0L

    // Starts disarmed: firing needs a face-up -> face-down transition, so
    // sensors (re)starting while the phone already lies face down never fire.
    private var armed = false

    fun reset() {
        faceDownSince = 0L
        lastBelowAt = 0L
        armed = false
    }

    fun onRawAccel(values: FloatArray, now: Long): Boolean {
        val z = values[2]
        if (z < FACE_DOWN) {
            if (faceDownSince == 0L || now - lastBelowAt > MAX_SAMPLE_GAP_MS) {
                // First below-threshold sample, or a delivery gap (batched
                // sensors): the hold clock restarts rather than crediting
                // the gap as held time.
                faceDownSince = now
            }
            lastBelowAt = now
            if (armed && now - faceDownSince >= HOLD_MS) {
                armed = false
                return true
            }
        } else if (z > FACE_UP) {
            faceDownSince = 0L
            lastBelowAt = 0L
            armed = true
        }
        return false
    }

    private companion object {
        const val FACE_DOWN = -8.6f
        const val FACE_UP = -5f
        const val HOLD_MS = 1000L
        const val MAX_SAMPLE_GAP_MS = 250L
    }
}

private fun magnitudeOf(values: FloatArray): Float =
    sqrt(values[0] * values[0] + values[1] * values[1] + values[2] * values[2])
