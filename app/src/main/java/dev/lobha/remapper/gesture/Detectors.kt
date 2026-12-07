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
class ChopDetector(private val onTrigger: () -> Unit) {

    private val gravity = FloatArray(3)
    private var lastPeakAt = 0L
    private var firstPeakAt = 0L
    private var peaks = 0
    private var cooldownUntil = 0L

    var sensitivity: Float = 1f

    fun onLinear(values: FloatArray, now: Long, rotating: Boolean) {
        if (rotating) {
            reset()
            return
        }
        evaluate(magnitudeOf(values), now)
    }

    /** Returns the high-passed magnitude so callers can share it with the twist gate. */
    fun onRawAccel(values: FloatArray, now: Long, rotating: Boolean): Float {
        var magnitudeSquared = 0f
        for (axis in 0..2) {
            gravity[axis] = ALPHA * gravity[axis] + (1 - ALPHA) * values[axis]
            val linear = values[axis] - gravity[axis]
            magnitudeSquared += linear * linear
        }
        val magnitude = sqrt(magnitudeSquared)
        if (rotating) {
            reset()
            return magnitude
        }
        evaluate(magnitude, now)
        return magnitude
    }

    fun reset() {
        peaks = 0
        firstPeakAt = 0L
    }

    private fun evaluate(magnitude: Float, now: Long) {
        if (now < cooldownUntil) return
        val threshold = BASE_THRESHOLD / sensitivity.coerceIn(0.4f, 2.5f)
        if (magnitude < threshold) return
        if (now - lastPeakAt < REFRACTORY_MS) return

        lastPeakAt = now
        if (now - firstPeakAt > WINDOW_MS) peaks = 0
        peaks++
        if (peaks == 1) firstPeakAt = now

        if (peaks >= REQUIRED_PEAKS) {
            peaks = 0
            cooldownUntil = now + COOLDOWN_MS
            onTrigger()
        }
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
class TwistDetector(private val onTrigger: () -> Unit) {

    private var lastSign = 0
    private var lastPeakAt = 0L
    private var swings = 0
    private var cooldownUntil = 0L

    var sensitivity: Float = 1f

    fun onGyro(values: FloatArray, now: Long, linearMagnitude: Float) {
        if (now < cooldownUntil) return
        if (linearMagnitude > MAX_LINEAR) {
            // A shake, not a twist: forget the half-finished gesture.
            reset()
            return
        }

        val x = abs(values[0])
        val y = abs(values[1])
        val z = abs(values[2])

        // Only count rotation that is clearly around the long axis; pitch and roll
        // belong to other motions (including a chop).
        if (y < AXIS_DOMINANCE * max(x, z)) return
        if (y < BASE_THRESHOLD / sensitivity.coerceIn(0.4f, 2.5f)) return
        if (now - lastPeakAt < REFRACTORY_MS) return

        if (now - lastPeakAt > WINDOW_MS) {
            swings = 0
            lastSign = 0
        }
        lastPeakAt = now

        val sign = if (values[1] > 0) 1 else -1
        if (swings == 0) {
            swings = 1
            lastSign = sign
            return
        }
        if (sign == lastSign) return

        swings++
        lastSign = sign
        if (swings >= REQUIRED_SWINGS) {
            swings = 0
            lastSign = 0
            cooldownUntil = now + COOLDOWN_MS
            onTrigger()
        }
    }

    fun reset() {
        swings = 0
        lastSign = 0
        lastPeakAt = 0L
    }

    private companion object {
        const val BASE_THRESHOLD = 3.15f
        const val AXIS_DOMINANCE = 1.05f
        const val MAX_LINEAR = 9.0f
        const val REFRACTORY_MS = 110L
        const val WINDOW_MS = 700L
        const val REQUIRED_SWINGS = 2
        const val COOLDOWN_MS = 1200L
    }
}

/**
 * Flip the phone face down and keep it there for a moment. Fires once per flip;
 * re-arms when the phone is turned back over.
 */
class FlipDetector(private val onTrigger: () -> Unit) {

    private var faceDownSince = 0L
    private var armed = true

    fun onRawAccel(values: FloatArray, now: Long) {
        val z = values[2]
        if (z < FACE_DOWN) {
            if (faceDownSince == 0L) faceDownSince = now
            if (armed && now - faceDownSince >= HOLD_MS) {
                armed = false
                onTrigger()
            }
        } else if (z > FACE_UP) {
            faceDownSince = 0L
            armed = true
        }
    }

    private companion object {
        const val FACE_DOWN = -8.6f
        const val FACE_UP = -5f
        const val HOLD_MS = 500L
    }
}

private fun magnitudeOf(values: FloatArray): Float =
    sqrt(values[0] * values[0] + values[1] * values[1] + values[2] * values[2])
