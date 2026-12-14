package dev.lobha.remapper.service

import android.hardware.Sensor
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorFeedTest {

    private class FakeRegistrar(
        var linearPresent: Boolean = true,
        var proximityPresent: Boolean = true,
        var proximityMaxRangeValue: Float = 5f,
    ) : SensorRegistrar {
        val registrations = mutableListOf<SensorRegistration>()
        var unregisterCalls = 0

        override fun hasSensor(sensorType: Int): Boolean = when (sensorType) {
            Sensor.TYPE_LINEAR_ACCELERATION -> linearPresent
            Sensor.TYPE_PROXIMITY -> proximityPresent
            else -> true
        }

        override fun proximityMaxRange(): Float = proximityMaxRangeValue

        override fun register(
            listener: SensorEventListener,
            sensorType: Int,
            delayUs: Int,
            maxReportLatencyUs: Int,
        ): Boolean {
            if (sensorType == Sensor.TYPE_LINEAR_ACCELERATION && !linearPresent) return false
            registrations += SensorRegistration(sensorType, delayUs, maxReportLatencyUs)
            return true
        }

        override fun unregisterAll(listener: SensorEventListener) {
            unregisterCalls++
            registrations.clear()
        }
    }

    private class RecordingSink : SensorFeed.Sink {
        val events = mutableListOf<String>()
        val proximity = mutableListOf<Boolean>()
        var lastHasLinear: Boolean? = null

        override fun onProximity(near: Boolean) {
            proximity += near
        }

        override fun onLinearAcceleration(values: FloatArray, nowMs: Long) {
            events += "lin@$nowMs"
        }

        override fun onAccelerometer(values: FloatArray, nowMs: Long, hasLinearSensor: Boolean) {
            events += "acc@$nowMs"
            lastHasLinear = hasLinearSensor
        }

        override fun onGyroscope(values: FloatArray, nowMs: Long) {
            events += "gyro@$nowMs"
        }
    }

    // ------------------------------------------------------------ policy

    @Test
    fun flipOnlyUsesSlowBatchedAccelerometer() {
        val regs = sensorRegistrations(
            SensorNeeds(chop = false, twist = false, flip = true),
            hasLinearSensor = true,
            hasProximitySensor = true,
        )
        assertEquals(
            listOf(
                SensorRegistration(
                    Sensor.TYPE_ACCELEROMETER,
                    SensorManager.SENSOR_DELAY_NORMAL,
                    200_000,
                ),
            ),
            regs,
        )
    }

    @Test
    fun allNeededRegistersThreeSensorsAtGameRate() {
        val regs = sensorRegistrations(SensorNeeds.ALL, hasLinearSensor = true, hasProximitySensor = true)
        assertEquals(
            listOf(
                SensorRegistration(Sensor.TYPE_LINEAR_ACCELERATION, SensorManager.SENSOR_DELAY_GAME, 0),
                SensorRegistration(Sensor.TYPE_ACCELEROMETER, SensorManager.SENSOR_DELAY_GAME, 0),
                SensorRegistration(Sensor.TYPE_GYROSCOPE, SensorManager.SENSOR_DELAY_GAME, 0),
                SensorRegistration(Sensor.TYPE_PROXIMITY, SensorManager.SENSOR_DELAY_NORMAL, 0),
            ),
            regs,
        )
    }

    @Test
    fun chopWithoutProximitySensorOmitsProximityRegistration() {
        val regs = sensorRegistrations(SensorNeeds.ALL, hasLinearSensor = true, hasProximitySensor = false)
        assertEquals(
            listOf(
                SensorRegistration(Sensor.TYPE_LINEAR_ACCELERATION, SensorManager.SENSOR_DELAY_GAME, 0),
                SensorRegistration(Sensor.TYPE_ACCELEROMETER, SensorManager.SENSOR_DELAY_GAME, 0),
                SensorRegistration(Sensor.TYPE_GYROSCOPE, SensorManager.SENSOR_DELAY_GAME, 0),
            ),
            regs,
        )
    }

    @Test
    fun chopWithoutLinearSensorFallsBackToAccelerometer() {
        val regs = sensorRegistrations(
            SensorNeeds(chop = true, twist = false, flip = false),
            hasLinearSensor = false,
            hasProximitySensor = true,
        )
        assertEquals(
            listOf(
                SensorRegistration(Sensor.TYPE_ACCELEROMETER, SensorManager.SENSOR_DELAY_GAME, 0),
                SensorRegistration(Sensor.TYPE_PROXIMITY, SensorManager.SENSOR_DELAY_NORMAL, 0),
            ),
            regs,
        )
    }

    @Test
    fun twistOnlyRegistersGyroscope() {
        val regs = sensorRegistrations(
            SensorNeeds(chop = false, twist = true, flip = false),
            hasLinearSensor = true,
            hasProximitySensor = true,
        )
        assertEquals(
            listOf(SensorRegistration(Sensor.TYPE_GYROSCOPE, SensorManager.SENSOR_DELAY_GAME, 0)),
            regs,
        )
    }

    @Test
    fun noneRegistersNothing() {
        assertTrue(
            sensorRegistrations(SensorNeeds.NONE, hasLinearSensor = true, hasProximitySensor = true).isEmpty(),
        )
    }

    // ------------------------------------------------------------- feed

    @Test
    fun pausedPrimaryRegistersNothingAndRefreshRespectsPause() {
        val registrar = FakeRegistrar()
        val feed = SensorFeed(registrar)
        val sink = RecordingSink()

        feed.claimPrimary(sink, SensorNeeds.ALL, paused = false)
        assertTrue(registrar.registrations.isNotEmpty())

        feed.setPrimaryPaused(true)
        assertTrue(registrar.registrations.isEmpty())

        // Regression: refreshing the needed set (a remap) while paused must
        // not re-register sensors whose samples would only be dropped.
        feed.refreshPrimary(SensorNeeds.ALL)
        assertTrue(registrar.registrations.isEmpty())

        feed.setPrimaryPaused(false)
        assertTrue(registrar.registrations.isNotEmpty())
    }

    @Test
    fun overrideSinkPreemptsPrimaryAndReleaseRestores() {
        val registrar = FakeRegistrar()
        val feed = SensorFeed(registrar)
        val primary = RecordingSink()
        val practice = RecordingSink()

        feed.claimPrimary(primary, SensorNeeds.ALL)
        feed.dispatch(Sensor.TYPE_GYROSCOPE, floatArrayOf(0f, 1f, 0f), 100)
        assertEquals(listOf("gyro@100"), primary.events)

        feed.claimOverride(practice)
        feed.dispatch(Sensor.TYPE_GYROSCOPE, floatArrayOf(0f, 1f, 0f), 200)
        assertEquals(listOf("gyro@200"), practice.events)
        assertEquals(1, primary.events.size)

        feed.releaseOverride(practice)
        feed.dispatch(Sensor.TYPE_GYROSCOPE, floatArrayOf(0f, 1f, 0f), 300)
        assertEquals(listOf("gyro@100", "gyro@300"), primary.events)
    }

    @Test
    fun overrideRunsEvenWhilePrimaryPaused() {
        val registrar = FakeRegistrar()
        val feed = SensorFeed(registrar)
        val primary = RecordingSink()
        val practice = RecordingSink()

        feed.claimPrimary(primary, SensorNeeds.ALL, paused = true)
        assertTrue(registrar.registrations.isEmpty())

        feed.claimOverride(practice)
        assertTrue(registrar.registrations.isNotEmpty())
        feed.dispatch(Sensor.TYPE_GYROSCOPE, floatArrayOf(0f, 1f, 0f), 100)
        assertEquals(listOf("gyro@100"), practice.events)
        assertTrue(primary.events.isEmpty())
    }

    @Test
    fun accelerometerReportsWhetherLinearSensorRegistered() {
        val withLinear = RecordingSink()
        SensorFeed(FakeRegistrar(linearPresent = true)).apply {
            claimPrimary(withLinear, SensorNeeds.ALL)
            dispatch(Sensor.TYPE_ACCELEROMETER, floatArrayOf(0f, 0f, 9.8f), 100)
        }
        assertEquals(true, withLinear.lastHasLinear)

        val withoutLinear = RecordingSink()
        SensorFeed(FakeRegistrar(linearPresent = false)).apply {
            claimPrimary(withoutLinear, SensorNeeds.ALL)
            dispatch(Sensor.TYPE_ACCELEROMETER, floatArrayOf(0f, 0f, 9.8f), 100)
        }
        assertEquals(false, withoutLinear.lastHasLinear)
    }

    @Test
    fun pausedPrimarySinkReceivesNothing() {
        val registrar = FakeRegistrar()
        val feed = SensorFeed(registrar)
        val sink = RecordingSink()
        feed.claimPrimary(sink, SensorNeeds.ALL, paused = true)
        feed.dispatch(Sensor.TYPE_GYROSCOPE, floatArrayOf(0f, 1f, 0f), 100)
        assertTrue(sink.events.isEmpty())
        assertFalse(registrar.registrations.isNotEmpty())
    }

    @Test
    fun proximityDispatchForwardsNearAndFar() {
        val feed = SensorFeed(FakeRegistrar(proximityMaxRangeValue = 5f))
        val sink = RecordingSink()
        feed.claimPrimary(sink, SensorNeeds.ALL)

        feed.dispatch(Sensor.TYPE_PROXIMITY, floatArrayOf(0f), 100)
        feed.dispatch(Sensor.TYPE_PROXIMITY, floatArrayOf(5f), 200)

        assertEquals(listOf(true, false), sink.proximity)
    }

    @Test
    fun proximityEventMaxRangeWinsOverRegistrarRange() {
        // Some OEMs' default-sensor range lookup comes up empty (the
        // Samsung failure mode): the firing sensor's own maximumRange
        // from the event must govern instead.
        val feed = SensorFeed(FakeRegistrar(proximityMaxRangeValue = 0f))
        val sink = RecordingSink()
        feed.claimPrimary(sink, SensorNeeds.ALL)

        feed.dispatch(Sensor.TYPE_PROXIMITY, floatArrayOf(0f), 100, sensorMaxRange = 5f)
        feed.dispatch(Sensor.TYPE_PROXIMITY, floatArrayOf(5f), 200, sensorMaxRange = 5f)

        assertEquals(listOf(true, false), sink.proximity)
    }

    @Test
    fun proximityFallsBackToBinaryWhenNoRangeAnywhere() {
        // No range from event or registrar: binary sensors report
        // 0 = near, anything else far. Events are never dropped.
        val feed = SensorFeed(FakeRegistrar(proximityMaxRangeValue = 0f))
        val sink = RecordingSink()
        feed.claimPrimary(sink, SensorNeeds.ALL)

        feed.dispatch(Sensor.TYPE_PROXIMITY, floatArrayOf(0f), 100)
        feed.dispatch(Sensor.TYPE_PROXIMITY, floatArrayOf(1f), 200)

        assertEquals(listOf(true, false), sink.proximity)
    }

    // ------------------------------------------------- sensorNeeds derivation

    private fun seq(vararg steps: Trigger) = CustomSequence(
        id = "s",
        steps = steps.toList(),
        action = ActionSpec(ActionType.NONE),
    )

    @Test
    fun needsNothingWhenAllUnmappedAndNoSequences() {
        val needs = sensorNeeds(
            actionTypes = mapOf(
                Trigger.GESTURE_CHOP to ActionType.NONE,
                Trigger.GESTURE_TWIST to ActionType.NONE,
                Trigger.GESTURE_FLIP to ActionType.NONE,
            ),
            sequences = emptyList(),
        )

        assertEquals(SensorNeeds.NONE, needs)
    }

    @Test
    fun mappedGestureNeedsSensors() {
        val needs = sensorNeeds(
            actionTypes = mapOf(Trigger.GESTURE_TWIST to ActionType.TORCH),
            sequences = emptyList(),
        )

        assertEquals(SensorNeeds(chop = false, twist = true, flip = false), needs)
    }

    @Test
    fun sequenceUsageNeedsSensorsEvenWhenUnmapped() {
        val needs = sensorNeeds(
            actionTypes = emptyMap(),
            sequences = listOf(seq(Trigger.KEY_SINGLE, Trigger.GESTURE_FLIP)),
        )

        assertEquals(SensorNeeds(chop = false, twist = false, flip = true), needs)
    }

    @Test
    fun mappedAndSequenceUsageCombine() {
        val needs = sensorNeeds(
            actionTypes = mapOf(
                Trigger.GESTURE_CHOP to ActionType.NONE,
                Trigger.GESTURE_FLIP to ActionType.CAMERA,
            ),
            sequences = listOf(seq(Trigger.GESTURE_CHOP, Trigger.KEY_DOUBLE)),
        )

        assertEquals(SensorNeeds(chop = true, twist = false, flip = true), needs)
    }

    @Test
    fun missingActionEntriesCountAsUnmapped() {
        val needs = sensorNeeds(actionTypes = emptyMap(), sequences = emptyList())

        assertEquals(SensorNeeds.NONE, needs)
    }
}
