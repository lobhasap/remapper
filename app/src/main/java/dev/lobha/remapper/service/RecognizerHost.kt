package dev.lobha.remapper.service

import dev.lobha.remapper.AppFormatters
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.gesture.GestureRecognizer
import dev.lobha.remapper.gesture.magnitudeOf
import kotlin.math.abs

/**
 * The one recognizer host behind the sensor-feed seam: owns the
 * [GestureRecognizer], sensitivity application, proximity forwarding
 * and twist-attempt diagnostics. Both adapters are taps on this module:
 * the live gesture service adds a fire tap ([onTrigger] → runtime),
 * the practice screen adds an observe tap ([onTrigger]/[onSample] →
 * counters, meters, rear-panel preview) and claims the host itself as
 * the feed's override sink. Previously three hand-written forwarding
 * layers (live sink, practice session, practice composable sink)
 * duplicated the magnitude fallback and the practice diagnostics
 * restated detector constants (0.8 rad/s activation, 600 ms quiet) that
 * had drifted from the detector's real thresholds — the diagnostic
 * could mislead exactly while tuning. Activation and window now read
 * the twist detector's own values via the recognizer, so the summary
 * is measured against the thresholds that actually gate firing.
 */
internal class RecognizerHost(
    private val recognizer: GestureRecognizer = GestureRecognizer(),
) : SensorFeed.Sink {

    /** Fire tap (live) / observe tap (practice): each detected trigger. */
    var onTrigger: ((Trigger) -> Unit)? = null

    /**
     * Observe tap for meter displays, called per sample with the
     * sample's timestamp and whichever magnitudes apply to its sensor
     * kind (linear magnitude for linear/raw-accel samples without a
     * linear sensor, yaw rate for gyro samples; null otherwise).
     * Throttling state writes is the observer's job.
     */
    var onSample: ((atMs: Long, linearMagnitude: Float?, yawRate: Float?) -> Unit)? = null

    /**
     * Diagnostic summary of the last twist attempt (peak yaw rate, axis
     * dominance at that peak, linear jolt, whether it fired), shown in
     * the practice UI so tuning is based on real sensor values.
     */
    var attemptSummary: String? = null
        private set

    private var attemptActive = false
    private var attemptFired = false
    private var peakYaw = 0f
    private var peakDominance = 0f
    private var attemptMaxLinear = 0f
    private var lastActiveAt = 0L

    fun setSensitivities(chop: Float, twist: Float) {
        recognizer.chopSensitivity = chop
        recognizer.twistSensitivity = twist
    }

    /** Clears every detector and any in-flight attempt diagnostic. */
    fun reset() {
        recognizer.reset()
        attemptActive = false
        attemptSummary = null
    }

    override fun onProximity(near: Boolean) {
        recognizer.setProximityNear(near)
    }

    override fun onLinearAcceleration(values: FloatArray, nowMs: Long) {
        val magnitude = magnitudeOf(values)
        attemptMaxLinear = maxOf(attemptMaxLinear, magnitude)
        recognizer.onLinearAcceleration(values, nowMs)?.let { onTrigger?.invoke(it) }
        onSample?.invoke(nowMs, magnitude, null)
    }

    override fun onAccelerometer(values: FloatArray, nowMs: Long, hasLinearSensor: Boolean) {
        // Meter/fallback magnitude, computed once here (previously
        // duplicated in the practice session and its composable sink).
        val magnitude = if (!hasLinearSensor) {
            (magnitudeOf(values) - 9.8f).coerceAtLeast(0f)
        } else {
            null
        }
        if (magnitude != null) {
            attemptMaxLinear = maxOf(attemptMaxLinear, magnitude)
        }
        recognizer.onAccelerometer(values, nowMs, hasLinearSensor)?.let { onTrigger?.invoke(it) }
        onSample?.invoke(nowMs, magnitude, null)
    }

    override fun onGyroscope(values: FloatArray, nowMs: Long) {
        observeTwistAttempt(values, nowMs)
        val trigger = recognizer.onGyroscope(values, nowMs)
        if (trigger == Trigger.GESTURE_TWIST) attemptFired = true
        if (trigger != null) onTrigger?.invoke(trigger)
        onSample?.invoke(nowMs, null, abs(values[1]))
    }

    /**
     * Tracks one twist attempt against the detector's own thresholds:
     * an attempt starts at the first sample at/above the activation yaw
     * the detector can actually count, and finalizes once samples stay
     * below it longer than the detector's swing window (the same gap
     * after which the detector forgets counted swings).
     */
    private fun observeTwistAttempt(values: FloatArray, now: Long) {
        // Finalize on quiet (below-activation) samples, not sampling gaps:
        // the gyro streams continuously at rest, so gaps never occur.
        if (attemptActive && now - lastActiveAt > recognizer.twistWindowMs) finalizeAttempt()
        val yaw = abs(values[1])
        if (yaw >= recognizer.twistActivationThreshold) {
            lastActiveAt = now
            if (!attemptActive) {
                attemptActive = true
                attemptFired = false
                peakYaw = 0f
                peakDominance = 0f
                attemptMaxLinear = 0f
                attemptSummary = null
            }
            if (yaw > peakYaw) {
                peakYaw = yaw
                peakDominance = yaw / maxOf(abs(values[0]), abs(values[2]), 0.01f)
            }
        }
    }

    private fun finalizeAttempt() {
        attemptActive = false
        attemptSummary = "Last twist: peak yaw ${AppFormatters.measurement(peakYaw, 1)} rad/s · " +
            "dominance ${AppFormatters.measurement(peakDominance, 2)} · " +
            "linear ${AppFormatters.measurement(attemptMaxLinear, 0)} · " +
            if (attemptFired) "fired" else "no fire"
    }
}
