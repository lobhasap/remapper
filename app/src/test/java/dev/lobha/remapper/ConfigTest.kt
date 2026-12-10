package dev.lobha.remapper

import dev.lobha.remapper.service.PaymentGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigTest {

    private class InMemoryStore : KeyValueStore {
        val values = mutableMapOf<String, Any>()

        override fun getBoolean(key: String, def: Boolean) = values[key] as? Boolean ?: def
        override fun getInt(key: String, def: Int) = values[key] as? Int ?: def
        override fun getLong(key: String, def: Long) = values[key] as? Long ?: def
        override fun getFloat(key: String, def: Float) = values[key] as? Float ?: def
        override fun getString(key: String, def: String?) = values[key] as? String ?: def
        override fun put(key: String, value: Boolean) {
            values[key] = value
        }

        override fun put(key: String, value: Int) {
            values[key] = value
        }

        override fun put(key: String, value: Long) {
            values[key] = value
        }

        override fun put(key: String, value: Float) {
            values[key] = value
        }

        override fun put(key: String, value: String) {
            values[key] = value
        }

        var putAllCalls = 0

        override fun putAll(entries: Map<String, Any>) {
            putAllCalls++
            values.putAll(entries)
        }

        override fun remove(key: String) {
            values.remove(key)
        }
    }

    private var now = 1_000L
    private val store = InMemoryStore()
    private val config = Config(store) { now }

    @Test
    fun defaultsMatchTheDocumentedBehaviour() {
        assertTrue(config.consumeKey)
        assertTrue(config.cameraShutterMode)
        assertFalse(config.gesturesEnabled)
        assertFalse(config.onlyWhenUnlocked)
        assertFalse(config.ignoreGesturesWhenLocked)
        assertFalse(config.ignoreCameraWhenLocked)
        assertFalse(config.batteryGuard)
        assertEquals(15, config.batteryGuardPercent)
        assertTrue(config.batteryGuardSaver)
        assertFalse(config.keepAccessibility)
        assertFalse(config.paymentGuard)
        assertEquals(PaymentGuard.PRESET_PACKAGES.toSet(), config.paymentGuardApps)
        assertFalse(config.pausedForPayment)
        assertEquals(2, config.hapticStrength)
        assertEquals(250, config.scanCode)

        assertEquals(ActionType.NONE, config.actionFor(Trigger.KEY_SINGLE).type)
        assertEquals(ActionType.TORCH, config.actionFor(Trigger.KEY_DOUBLE).type)
        assertEquals(ActionType.SCREENSHOT, config.actionFor(Trigger.KEY_LONG).type)
        assertEquals(ActionType.CAMERA, config.actionFor(Trigger.GESTURE_TWIST).type)
        assertEquals(ActionType.RINGER_CYCLE, config.actionFor(Trigger.GESTURE_FLIP).type)
    }

    @Test
    fun hapticStrengthIsClamped() {
        config.hapticStrength = 9
        assertEquals(3, config.hapticStrength)

        config.hapticStrength = -1
        assertEquals(0, config.hapticStrength)
    }

    @Test
    fun batteryPercentIsClamped() {
        config.batteryGuardPercent = 0
        assertEquals(1, config.batteryGuardPercent)

        config.batteryGuardPercent = 99
        assertEquals(50, config.batteryGuardPercent)
    }

    @Test
    fun actionsRoundTripThroughJson() {
        val spec = ActionSpec(ActionType.OPEN_APP, ActionParams.App("com.example", "Example"))
        config.setAction(Trigger.KEY_SINGLE, spec)

        assertEquals(spec, config.actionFor(Trigger.KEY_SINGLE))
        // A fresh Config over the same storage sees the same value.
        assertEquals(spec, Config(store) { now }.actionFor(Trigger.KEY_SINGLE))
    }

    @Test
    fun unknownStoredActionFallsBackToTheDefault() {
        store.put("actions", """{"key.double":{"type":"GONE_IN_V2"}}""")
        assertEquals(ActionType.TORCH, config.actionFor(Trigger.KEY_DOUBLE).type)
    }

    @Test
    fun corruptActionJsonFallsBackToTheDefault() {
        store.put("actions", "not json")
        assertEquals(ActionType.TORCH, config.actionFor(Trigger.KEY_DOUBLE).type)
    }

    @Test
    fun resetActionsRestoresTheDefaults() {
        config.setAction(Trigger.KEY_DOUBLE, ActionSpec(ActionType.CAMERA))

        config.resetActions()

        assertEquals(ActionType.TORCH, config.actionFor(Trigger.KEY_DOUBLE).type)
    }

    @Test
    fun learningExpiresAfterTwentySeconds() {
        config.learning = true
        assertTrue(config.learning)

        now += 19_000
        assertTrue(config.learning)

        now += 2_000
        assertFalse(config.learning)
    }

    @Test
    fun settingsSnapshotRoundTrips() {
        val snapshot = Settings.defaults().copy(
            consumeKey = false,
            cameraShutter = false,
            gesturesEnabled = true,
            onlyWhenUnlocked = true,
            ignoreGesturesWhenLocked = true,
            ignoreCameraWhenLocked = true,
            batteryGuard = true,
            batteryGuardPercent = 20,
            batteryGuardSaver = false,
            hapticStrength = 3,
            chopSensitivity = 1.4f,
            twistSensitivity = 0.7f,
            keepAccessibility = true,
            paymentGuard = true,
            paymentGuardApps = setOf("com.example.bank", "com.example.upi"),
        )

        config.save(snapshot)

        assertEquals(snapshot, config.settings())
        assertFalse(config.consumeKey)
        assertTrue(config.gesturesEnabled)
    }

    @Test
    fun settingsDefaultsMatchConfigDefaults() {
        assertEquals(Settings.defaults(), Config(store) { now }.settings())
    }

    @Test
    fun sensitivityAndHapticsClampOnWriteAndRead() {
        config.chopSensitivity = 99f
        assertEquals(Config.SENSITIVITY_MAX, config.chopSensitivity)
        config.twistSensitivity = -1f
        assertEquals(Config.SENSITIVITY_MIN, config.twistSensitivity)

        // Corrupted stored values clamp on read too.
        store.put("haptic_strength", 99)
        assertEquals(Config.HAPTIC_MAX, config.hapticStrength)
        store.put("chop_sensitivity", 42f)
        assertEquals(Config.SENSITIVITY_MAX, config.chopSensitivity)
    }

    @Test
    fun paymentWatchAppsRoundTripAndCanBeEmptied() {
        config.paymentGuardApps = setOf("com.example.bank")
        assertEquals(setOf("com.example.bank"), Config(store) { now }.paymentGuardApps)

        // An explicitly stored empty set stays empty, not back to the presets.
        config.paymentGuardApps = emptySet()
        assertEquals(emptySet<String>(), Config(store) { now }.paymentGuardApps)
    }

    @Test
    fun pausedForPaymentPersists() {
        config.pausedForPayment = true
        config.pausedForPaymentAt = 123_456L
        assertTrue(Config(store) { now }.pausedForPayment)
        assertEquals(123_456L, Config(store) { now }.pausedForPaymentAt)
        config.pausedForPayment = false
        config.pausedForPaymentAt = 0L
        assertFalse(Config(store) { now }.pausedForPayment)
        assertEquals(0L, Config(store) { now }.pausedForPaymentAt)
    }

    @Test
    fun scanCodeAndDeviceIdPersist() {
        config.scanCode = 253
        config.deviceId = 2

        val reopened = Config(store) { now }
        assertEquals(253, reopened.scanCode)
        assertEquals(2, reopened.deviceId)
    }

    @Test
    fun normalizedClampsEveryBoundedField() {
        val n = Settings.defaults().copy(
            batteryGuardPercent = 999,
            hapticStrength = 99,
            chopSensitivity = 99f,
            twistSensitivity = -1f,
            rearStartMinutes = -5,
            rearEndMinutes = 5000,
        ).normalized()

        assertEquals(50, n.batteryGuardPercent)
        assertEquals(3, n.hapticStrength)
        assertEquals(Config.SENSITIVITY_MAX, n.chopSensitivity)
        assertEquals(Config.SENSITIVITY_MIN, n.twistSensitivity)
        assertEquals(0, n.rearStartMinutes)
        assertEquals(1439, n.rearEndMinutes)
    }

    @Test
    fun saveWritesOneAtomicBatchAndNormalizes() {
        val batchStore = InMemoryStore()
        val c = Config(batchStore) { now }

        c.save(Settings.defaults().copy(consumeKey = false, rearStartMinutes = 9999))

        assertEquals(1, batchStore.putAllCalls)
        assertEquals(1439, c.rearStartMinutes)
        assertFalse(c.consumeKey)
    }
}
