package dev.lobha.remapper.gesture

import dev.lobha.remapper.Config
import dev.lobha.remapper.Trigger
import kotlin.math.abs

/**
 * Turns sensor samples into at most one motion trigger per episode.
 *
 * The interface is one method per sensor; detectors, cross-gesture gating,
 * thresholds, sensitivity clamping and episode arbitration are implementation.
 * GestureService only registers sensors and forwards samples.
 */
class GestureRecognizer {

    private val chop = ChopDetector()
    private val twist = TwistDetector()
    private val flip = FlipDetector()

    private var lastLinearMagnitude = 0f
    private var lastHighRotationAt = 0L
    private var lastGestureAt: Long? = null
    private var proximityNear = false

    var chopSensitivity: Float
        get() = chop.sensitivity
        set(value) {
            chop.sensitivity = value.coerceIn(Config.SENSITIVITY_MIN, Config.SENSITIVITY_MAX)
        }

    var twistSensitivity: Float
        get() = twist.sensitivity
        set(value) {
            twist.sensitivity = value.coerceIn(Config.SENSITIVITY_MIN, Config.SENSITIVITY_MAX)
        }

    /** Detector-true twist diagnostics inputs (see TwistDetector). */
    val twistActivationThreshold: Float get() = twist.activationThreshold
    val twistWindowMs: Long get() = twist.windowMs

    /**
     * Proximity coverage (pocket, case, face against a surface): while
     * near, chop detection is suppressed and any half-counted chop is
     * discarded — walking/rummaging peaks in a pocket must never read as
     * a deliberate chop. Twist/flip are unaffected (their own patterns
     * already exclude pocket motion). Magnitude still feeds the twist
     * linear gate while near.
     */
    fun setProximityNear(near: Boolean) {
        proximityNear = near
        if (near) chop.reset()
    }

    fun onLinearAcceleration(values: FloatArray, now: Long): Trigger? {
        flip.onLinear(values, now)
        val fired = chop.onLinear(values, now, recentlyRotating(now))
        lastLinearMagnitude = chop.lastMagnitude
        if (proximityNear) {
            chop.reset()
            return null
        }
        return if (fired) emit(Trigger.GESTURE_CHOP, now) else null
    }

    fun onAccelerometer(values: FloatArray, now: Long, hasLinearSensor: Boolean): Trigger? {
        if (flip.onRawAccel(values, now)) return emit(Trigger.GESTURE_FLIP, now)
        if (!hasLinearSensor) {
            val fired = chop.onRawAccel(values, now, recentlyRotating(now))
            lastLinearMagnitude = chop.lastMagnitude
            if (proximityNear) {
                chop.reset()
                return null
            }
            if (fired) return emit(Trigger.GESTURE_CHOP, now)
        }
        return null
    }

    fun onGyroscope(values: FloatArray, now: Long): Trigger? {
        flip.onGyro(values, now)
        // Only rotation around the phone's long axis means "twist"; pitch and
        // roll are how a chop moves, so they must not suppress chop detection.
        if (abs(values[1]) > ROTATION_GATE) lastHighRotationAt = now
        // Twist is three rapid alternating yaw swings (detector window);
        // a flip-over-and-back is only two, so it can never complete one.
        return if (twist.onGyro(values, now, lastLinearMagnitude)) {
            emit(Trigger.GESTURE_TWIST, now)
        } else {
            null
        }
    }

    private fun recentlyRotating(now: Long): Boolean = now - lastHighRotationAt < ROTATION_HOLD_MS

    /** One motion episode fires one trigger; the next needs a fresh gesture. */
    private fun emit(trigger: Trigger, now: Long): Trigger? {
        val last = lastGestureAt
        if (last != null && now - last < ARBITRATION_MS) return null
        lastGestureAt = now
        chop.reset()
        twist.reset()
        flip.reset()
        return trigger
    }

    /** Clears every detector; call when sensors are (re)registered. */
    fun reset() {
        chop.reset()
        twist.reset()
        flip.reset()
    }

    private companion object {
        const val ROTATION_GATE = 4.0f
        const val ROTATION_HOLD_MS = 220L
        const val ARBITRATION_MS = 1000L
    }
}
