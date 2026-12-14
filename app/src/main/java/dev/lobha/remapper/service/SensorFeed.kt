package dev.lobha.remapper.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.Trigger

/** Which motion gestures currently need sensors (mapped, or used by a custom sequence). */
internal data class SensorNeeds(val chop: Boolean, val twist: Boolean, val flip: Boolean) {
    companion object {
        val ALL = SensorNeeds(chop = true, twist = true, flip = true)
        val NONE = SensorNeeds(chop = false, twist = false, flip = false)
    }
}

/**
 * Pure needs derivation: a motion gesture needs its sensors when it is
 * mapped to a real action OR used by any custom sequence (steps fire
 * even when the sequence's own output is Do nothing). Missing entries
 * in [actionTypes] count as unmapped. Lives beside
 * [sensorRegistrations] so the whole "which sensors for which
 * mappings" decision is one pure policy, tested end to end; adapters
 * supply only the inputs (action map, stored sequences).
 */
internal fun sensorNeeds(
    actionTypes: Map<Trigger, ActionType>,
    sequences: List<CustomSequence>,
): SensorNeeds {
    fun needed(trigger: Trigger): Boolean {
        val mapped = (actionTypes[trigger] ?: ActionType.NONE) != ActionType.NONE
        return mapped || sequences.any { trigger in it.steps }
    }
    return SensorNeeds(
        chop = needed(Trigger.GESTURE_CHOP),
        twist = needed(Trigger.GESTURE_TWIST),
        flip = needed(Trigger.GESTURE_FLIP),
    )
}

/** One sensor registration the feed applies. */
internal data class SensorRegistration(
    val sensorType: Int,
    val delayUs: Int,
    val maxReportLatencyUs: Int,
)

/**
 * Pure registration policy: only the sensors the needed gestures can fire
 * on are registered; anything mapped to Do nothing and unused by a
 * sequence costs no sensor power. Flip-only runs the accelerometer slow
 * and batched (plenty for a 1 s hold); everything else runs at game rate
 * for low latency. Chop falls back to the raw accelerometer when no
 * linear-acceleration sensor exists.
 */
internal fun sensorRegistrations(
    needed: SensorNeeds,
    hasLinearSensor: Boolean,
    hasProximitySensor: Boolean,
): List<SensorRegistration> {
    val out = mutableListOf<SensorRegistration>()
    val linear = needed.chop && hasLinearSensor
    if (linear) {
        out += SensorRegistration(Sensor.TYPE_LINEAR_ACCELERATION, SensorManager.SENSOR_DELAY_GAME, 0)
    }
    val accelNeeded = needed.flip || (needed.chop && !linear)
    if (accelNeeded) {
        val flipOnly = needed.flip && !needed.chop && !needed.twist
        out += if (flipOnly) {
            SensorRegistration(Sensor.TYPE_ACCELEROMETER, SensorManager.SENSOR_DELAY_NORMAL, 200_000)
        } else {
            SensorRegistration(Sensor.TYPE_ACCELEROMETER, SensorManager.SENSOR_DELAY_GAME, 0)
        }
    }
    if (needed.twist) {
        out += SensorRegistration(Sensor.TYPE_GYROSCOPE, SensorManager.SENSOR_DELAY_GAME, 0)
    }
    // Proximity rides along only for chop: near (covered/in a pocket) is
    // the pocket signal that gates chop false positives; the sensor is
    // change-only, so this costs almost nothing.
    if (needed.chop && hasProximitySensor) {
        out += SensorRegistration(Sensor.TYPE_PROXIMITY, SensorManager.SENSOR_DELAY_NORMAL, 0)
    }
    return out
}

/** Registration seam: the production adapter wraps SensorManager; tests fake it. */
internal interface SensorRegistrar {
    fun hasSensor(sensorType: Int): Boolean

    /** Maximum range of the proximity sensor, or 0 when absent. */
    fun proximityMaxRange(): Float

    /**
     * The proximity sensor to register, or null when absent. The
     * production adapter prefers a wakeup-capable instance: on several
     * OEMs (notably Samsung) the default non-wakeup proximity sensor
     * delivers nothing while the screen is off — exactly when pocket
     * coverage matters — while a wakeup variant in the sensor list does.
     */
    fun proximitySensor(): Sensor? = null

    /** Registers [listener] for [sensorType]; false when the sensor is absent. */
    fun register(listener: SensorEventListener, sensorType: Int, delayUs: Int, maxReportLatencyUs: Int): Boolean

    fun unregisterAll(listener: SensorEventListener)
}

/** Production [SensorRegistrar] over the system [SensorManager]. */
internal class SensorManagerRegistrar(private val sensorManager: SensorManager) : SensorRegistrar {

    override fun hasSensor(sensorType: Int): Boolean =
        if (sensorType == Sensor.TYPE_PROXIMITY) {
            proximitySensor() != null
        } else {
            sensorManager.getDefaultSensor(sensorType) != null
        }

    override fun proximitySensor(): Sensor? =
        sensorManager.getSensorList(Sensor.TYPE_PROXIMITY)
            .firstOrNull { it.isWakeUpSensor() }
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
            ?: sensorManager.getSensorList(Sensor.TYPE_PROXIMITY).firstOrNull()

    override fun proximityMaxRange(): Float = proximitySensor()?.maximumRange ?: 0f

    override fun register(
        listener: SensorEventListener,
        sensorType: Int,
        delayUs: Int,
        maxReportLatencyUs: Int,
    ): Boolean {
        val sensor = if (sensorType == Sensor.TYPE_PROXIMITY) {
            proximitySensor()
        } else {
            sensorManager.getDefaultSensor(sensorType)
        } ?: return false
        return sensorManager.registerListener(listener, sensor, delayUs, maxReportLatencyUs)
    }

    override fun unregisterAll(listener: SensorEventListener) = sensorManager.unregisterListener(listener)
}

/**
 * The one owner of sensor registration, suppression and sample forwarding.
 *
 * Two adapters feed through this seam: the live gesture listener (the
 * primary sink) and the practice screen (the override sink). While an
 * override is claimed it alone receives samples and the primary goes
 * silent — the practice view owns detection while open, with no global
 * flag for other modules to forget. While the primary is paused (battery
 * or lock guard), no registration exists at all, and refreshes of the
 * needed set respect the pause instead of re-registering sensors whose
 * samples would only be dropped.
 */
internal class SensorFeed(private val registrar: SensorRegistrar) : SensorEventListener {

    /** Where samples go: the recognizer-shaped surface both adapters share. */
    interface Sink {
        fun onLinearAcceleration(values: FloatArray, nowMs: Long)
        fun onAccelerometer(values: FloatArray, nowMs: Long, hasLinearSensor: Boolean)
        fun onGyroscope(values: FloatArray, nowMs: Long)

        /** Proximity coverage changed (near = covered, e.g. in a pocket). */
        fun onProximity(near: Boolean) {}
    }

    private var primarySink: Sink? = null
    private var primaryNeeds = SensorNeeds.NONE
    private var primaryPaused = false
    private var overrideSink: Sink? = null
    private var overrideNeeds = SensorNeeds.ALL
    private var linearRegistered = false
    private var registered = false

    fun claimPrimary(sink: Sink, needs: SensorNeeds, paused: Boolean = false) {
        primarySink = sink
        primaryNeeds = needs
        primaryPaused = paused
        apply()
    }

    fun refreshPrimary(needs: SensorNeeds) {
        primaryNeeds = needs
        apply()
    }

    fun setPrimaryPaused(paused: Boolean) {
        primaryPaused = paused
        apply()
    }

    fun releasePrimary(sink: Sink) {
        if (primarySink === sink) {
            primarySink = null
            apply()
        }
    }

    fun claimOverride(sink: Sink, needs: SensorNeeds = SensorNeeds.ALL) {
        overrideSink = sink
        overrideNeeds = needs
        apply()
    }

    fun releaseOverride(sink: Sink) {
        if (overrideSink === sink) {
            overrideSink = null
            apply()
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        // Sensor timestamps (not delivery time): correct under batching.
        dispatch(
            event.sensor.type,
            event.values,
            event.timestamp / 1_000_000,
            event.sensor.maximumRange,
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /**
     * Forwards one sample to the effective sink; internal so tests drive
     * it without SensorEvent. [sensorMaxRange] is the firing sensor's own
     * maximum range (proximity near/far judgement); 0 falls back to the
     * registrar's proximity range, then to binary 0 = near — proximity
     * events are never dropped just because a range lookup came up empty
     * (an OEM quirk seen on some Samsung models).
     */
    internal fun dispatch(
        sensorType: Int,
        values: FloatArray,
        nowMs: Long,
        sensorMaxRange: Float = 0f,
    ) {
        val sink = overrideSink ?: primarySink ?: return
        if (overrideSink == null && primaryPaused) return
        when (sensorType) {
            Sensor.TYPE_LINEAR_ACCELERATION -> sink.onLinearAcceleration(values, nowMs)
            Sensor.TYPE_ACCELEROMETER -> sink.onAccelerometer(values, nowMs, linearRegistered)
            Sensor.TYPE_GYROSCOPE -> sink.onGyroscope(values, nowMs)
            Sensor.TYPE_PROXIMITY -> {
                val maxRange = if (sensorMaxRange > 0f) {
                    sensorMaxRange
                } else {
                    registrar.proximityMaxRange()
                }
                val near = if (maxRange > 0f) values[0] < maxRange else values[0] == 0f
                sink.onProximity(near)
            }
        }
    }

    private fun apply() {
        val sink = overrideSink ?: primarySink
        val active = sink != null && (overrideSink != null || !primaryPaused)
        if (!active) {
            if (registered) registrar.unregisterAll(this)
            registered = false
            linearRegistered = false
            return
        }
        val needs = if (overrideSink != null) overrideNeeds else primaryNeeds
        registrar.unregisterAll(this)
        linearRegistered = false
        val hasLinear = registrar.hasSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        val hasProximity = registrar.hasSensor(Sensor.TYPE_PROXIMITY)
        for (registration in sensorRegistrations(needs, hasLinear, hasProximity)) {
            val ok = registrar.register(
                this,
                registration.sensorType,
                registration.delayUs,
                registration.maxReportLatencyUs,
            )
            if (registration.sensorType == Sensor.TYPE_LINEAR_ACCELERATION) {
                linearRegistered = ok
            }
        }
        registered = true
    }
}

/** The process-wide feed shared by the live adapter and the practice adapter. */
internal object SensorFeeds {

    @Volatile
    private var sharedFeed: SensorFeed? = null

    fun shared(context: Context): SensorFeed {
        sharedFeed?.let { return it }
        return synchronized(this) {
            sharedFeed ?: SensorFeed(
                SensorManagerRegistrar(
                    context.applicationContext.getSystemService(SensorManager::class.java)
                        ?: error("SensorManager unavailable"),
                ),
            ).also { sharedFeed = it }
        }
    }
}
