package dev.lobha.remapper.ui

import android.hardware.Sensor
import android.hardware.SensorEventListener
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.service.RecognizerHost
import dev.lobha.remapper.service.SensorFeed
import dev.lobha.remapper.service.SensorRegistrar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeSessionTest {

    private class FakeRegistrar : SensorRegistrar {
        var registerCalls = 0
        var unregisterCalls = 0

        override fun hasSensor(sensorType: Int): Boolean = true

        override fun proximityMaxRange(): Float = 5f

        override fun register(
            listener: SensorEventListener,
            sensorType: Int,
            delayUs: Int,
            maxReportLatencyUs: Int,
        ): Boolean {
            registerCalls++
            return true
        }

        override fun unregisterAll(listener: SensorEventListener) {
            unregisterCalls++
        }
    }

    private class Harness {
        val registrar = FakeRegistrar()
        val feed = SensorFeed(registrar)
        val host = RecognizerHost().apply { setSensitivities(1f, 1f) }
        val rearFlashes = mutableListOf<Trigger>()
        var haptics = 0
        val screenOn = mutableListOf<Boolean>()

        val session = PracticeSession(
            host = host,
            feed = feed,
            onRearFlash = { rearFlashes += it },
            onHaptic = { haptics++ },
            keepScreenOn = { screenOn += it },
        )

        fun linear(x: Float, at: Long) =
            feed.dispatch(Sensor.TYPE_LINEAR_ACCELERATION, floatArrayOf(x, 0f, 0f), at)

        fun gyro(y: Float, at: Long, x: Float = 0f, z: Float = 0f) =
            feed.dispatch(Sensor.TYPE_GYROSCOPE, floatArrayOf(x, y, z), at)
    }

    @Test
    fun startClaimsOverrideAndStopReleases() {
        val h = Harness()

        h.session.start()
        assertTrue(h.registrar.registerCalls > 0)
        assertEquals(listOf(true), h.screenOn)

        // Idempotent: a second start does not re-claim.
        val callsAfterStart = h.registrar.registerCalls
        h.session.start()
        assertEquals(callsAfterStart, h.registrar.registerCalls)

        h.session.stop()
        assertTrue(h.registrar.unregisterCalls > 0)
        assertEquals(listOf(true, false), h.screenOn)

        // Idempotent stop as well.
        val unregisters = h.registrar.unregisterCalls
        h.session.stop()
        assertEquals(unregisters, h.registrar.unregisterCalls)
    }

    @Test
    fun detectionCountsFlashesAndHaptics() {
        val h = Harness()
        h.session.start()

        h.linear(20f, 1000)
        assertNull(h.session.detected.value)
        h.linear(20f, 1200)

        assertEquals(Trigger.GESTURE_CHOP, h.session.detected.value)
        assertEquals(mapOf(Trigger.GESTURE_CHOP to 1), h.session.counts.value)
        assertEquals(listOf(Trigger.GESTURE_CHOP), h.rearFlashes)
        assertEquals(1, h.haptics)
    }

    @Test
    fun meterUpdatesAreThrottledTo50Ms() {
        val h = Harness()
        h.session.start()

        h.gyro(1f, 1000)
        assertEquals(1f, h.session.twistMag.value, 0.001f)

        h.gyro(2f, 1030)
        assertEquals(1f, h.session.twistMag.value, 0.001f)

        h.gyro(3f, 1060)
        assertEquals(3f, h.session.twistMag.value, 0.001f)
    }

    @Test
    fun twistSummarySurfacesAfterQuietSample() {
        val h = Harness()
        h.session.start()

        h.gyro(2.2f, 1000, x = 0.5f, z = 0.5f)
        h.gyro(-2.2f, 1300, x = -0.5f, z = 0.5f)
        h.gyro(2.2f, 1600, x = 0.5f, z = 0.5f)
        assertEquals(mapOf(Trigger.GESTURE_TWIST to 1), h.session.counts.value)

        h.gyro(0.1f, 2300)
        val summary = h.session.twistSummary.value
        assertTrue(summary != null && summary.contains("peak yaw 2.2 rad/s"))
        assertTrue(summary!!.contains("fired"))
    }

    @Test
    fun stopUnwiresTapsSoLaterSamplesAreIgnored() {
        val h = Harness()
        h.session.start()
        h.session.stop()

        h.linear(20f, 1000)
        h.linear(20f, 1200)

        assertNull(h.session.detected.value)
        assertTrue(h.session.counts.value.isEmpty())
        assertTrue(h.rearFlashes.isEmpty())
        assertEquals(0, h.haptics)
    }
}
