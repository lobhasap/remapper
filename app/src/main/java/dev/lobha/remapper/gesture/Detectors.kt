package dev.lobha.remapper.gesture

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Motorola-style "chop chop": two sharp peaks of linear acceleration in quick
 * succession. Works on raw accelerometer input too, by high-pass filtering gravity.
 */
class ChopDetector(private val onTrigger: () -> Unit) {

    private val gravity = FloatArray(3)
    private var lastPeakAt = 0L
    private var firstPeakAt = 0L
    private var peaks = 0
    private var cooldownUntil = 0L

    var sensitivity: Float = 1f

    fun onLinear(values: FloatArray, now: Long) {
        val magnitude = sqrt(
            values[0] * values[0] + values[1] * values[1] + values[2] * values[2],
        )
        evaluate(magnitude, now)
    }

    fun onRawAccel(values: FloatArray, now: Long) {
        var magnitudeSquared = 0f
        for (axis in 0..2) {
            gravity[axis] = ALPHA * gravity[axis] + (1 - ALPHA) * values[axis]
            val linear = values[axis] - gravity[axis]
            magnitudeSquared += linear * linear
        }
        evaluate(sqrt(magnitudeSquared), now)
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
        const val BASE_THRESHOLD = 13.5f
        const val REFRACTORY_MS = 90L
        const val WINDOW_MS = 780L
        const val REQUIRED_PEAKS = 2
        const val COOLDOWN_MS = 1200L
    }
}

/**
 * Motorola-style "twist to camera": two alternating yaw swings. Gyroscope Y is the
 * long axis of the phone, which is what a wrist twist rotates around.
 */
class TwistDetector(private val onTrigger: () -> Unit) {

    private var lastSign = 0
    private var lastPeakAt = 0L
    private var swings = 0
    private var cooldownUntil = 0L

    var sensitivity: Float = 1f

    fun onGyro(values: FloatArray, now: Long) {
        if (now < cooldownUntil) return

        val velocity = values[1]
        val threshold = BASE_THRESHOLD / sensitivity.coerceIn(0.4f, 2.5f)
        if (abs(velocity) < threshold) return
        if (now - lastPeakAt < REFRACTORY_MS) return

        if (now - lastPeakAt > WINDOW_MS) {
            swings = 0
            lastSign = 0
        }
        lastPeakAt = now

        val sign = if (velocity > 0) 1 else -1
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

    private companion object {
        const val BASE_THRESHOLD = 3.2f
        const val REFRACTORY_MS = 110L
        const val WINDOW_MS = 750L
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
