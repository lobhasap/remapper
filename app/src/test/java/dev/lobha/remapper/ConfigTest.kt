package dev.lobha.remapper

import dev.lobha.remapper.service.PaymentGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private typealias InMemoryStore = FakeKeyValueStore

class ConfigTest {

    private var now = 1_000L
    private val store = InMemoryStore()
    private val config = Config(store) { now }

    @Test
    fun defaultsMatchTheDocumentedBehaviour() {
        val s = config.settings()
        assertTrue(s.consumeKey)
        assertTrue(s.cameraShutter)
        assertFalse(s.gesturesEnabled)
        assertFalse(s.onlyWhenUnlocked)
        assertFalse(s.ignoreGesturesWhenLocked)
        assertFalse(s.ignoreCameraWhenLocked)
        assertFalse(s.batteryGuard)
        assertEquals(15, s.batteryGuardPercent)
        assertTrue(s.batteryGuardSaver)
        assertFalse(s.keepAccessibility)
        assertFalse(s.paymentGuard)
        assertEquals(PaymentGuard.PRESET_PACKAGES.toSet(), s.paymentGuardApps)
        assertFalse(config.pausedForPayment)
        assertEquals(2, s.hapticStrength)
        // JVM stub reports no Nothing brand, so the device default is 0
        // here; on a Nothing phone defaultScanCodeForDevice() is 250.
        assertEquals(Config.defaultScanCodeForDevice(), config.keyIdentity.scanCode)

        assertEquals(ActionType.NONE, config.actionFor(Trigger.KEY_SINGLE).type)
        assertEquals(ActionType.TORCH, config.actionFor(Trigger.KEY_DOUBLE).type)
        assertEquals(ActionType.SCREENSHOT, config.actionFor(Trigger.KEY_LONG).type)
        assertEquals(ActionType.CAMERA, config.actionFor(Trigger.GESTURE_TWIST).type)
        assertEquals(ActionType.RINGER_CYCLE, config.actionFor(Trigger.GESTURE_FLIP).type)
    }

    @Test
    fun hapticStrengthIsClamped() {
        config.save(config.settings().copy(hapticStrength = 9))
        assertEquals(3, config.settings().hapticStrength)

        config.save(config.settings().copy(hapticStrength = -1))
        assertEquals(0, config.settings().hapticStrength)
    }

    @Test
    fun batteryPercentIsClamped() {
        config.save(config.settings().copy(batteryGuardPercent = 0))
        assertEquals(1, config.settings().batteryGuardPercent)

        config.save(config.settings().copy(batteryGuardPercent = 99))
        assertEquals(50, config.settings().batteryGuardPercent)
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
        config.keyIdentity.startLearning()
        assertTrue(config.keyIdentity.isLearning)

        now += 19_000
        assertTrue(config.keyIdentity.isLearning)

        now += 2_000
        assertFalse(config.keyIdentity.isLearning)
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
        assertFalse(config.settings().consumeKey)
        assertTrue(config.settings().gesturesEnabled)
    }

    @Test
    fun everySettingsFieldRoundTrips() {
        // Every field differs from its default, so a save()/settings()
        // omission for any field (the rear* fields included) fails here.
        val expected = Settings.defaults().copy(
            consumeKey = false,
            cameraShutter = false,
            gesturesEnabled = true,
            onlyWhenUnlocked = true,
            ignoreGesturesWhenLocked = true,
            ignoreCameraWhenLocked = true,
            batteryGuard = true,
            batteryGuardPercent = 33,
            batteryGuardSaver = false,
            hapticStrength = 1,
            chopSensitivity = 1.7f,
            twistSensitivity = 0.7f,
            keepAccessibility = true,
            paymentGuard = true,
            paymentGuardApps = setOf("com.example.bank", "com.example.pay"),
            rearMatrixDisplay = true,
            rearScheduleEnabled = true,
            rearStartMinutes = 61,
            rearEndMinutes = 1300,
        )

        config.save(expected)

        assertEquals(expected, Config(store) { now }.settings())
    }

    @Test
    fun settingsDefaultsMatchConfigDefaults() {
        assertEquals(Settings.defaults(), Config(store) { now }.settings())
    }

    @Test
    fun sensitivityAndHapticsClampOnWriteAndRead() {
        config.save(config.settings().copy(chopSensitivity = 99f))
        assertEquals(Config.SENSITIVITY_MAX, config.settings().chopSensitivity)
        config.save(config.settings().copy(twistSensitivity = -1f))
        assertEquals(Config.SENSITIVITY_MIN, config.settings().twistSensitivity)

        // Corrupted stored values clamp on read too.
        store.put("haptic_strength", 99)
        assertEquals(Config.HAPTIC_MAX, config.settings().hapticStrength)
        store.put("chop_sensitivity", 42f)
        assertEquals(Config.SENSITIVITY_MAX, config.settings().chopSensitivity)
    }

    @Test
    fun paymentWatchAppsRoundTripAndCanBeEmptied() {
        config.save(config.settings().copy(paymentGuardApps = setOf("com.example.bank")))
        assertEquals(setOf("com.example.bank"), Config(store) { now }.settings().paymentGuardApps)

        // An explicitly stored empty set stays empty, not back to the presets.
        config.save(config.settings().copy(paymentGuardApps = emptySet()))
        assertEquals(emptySet<String>(), Config(store) { now }.settings().paymentGuardApps)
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
        config.keyIdentity.onLearned(scanCode = 253, deviceId = 2)

        val reopened = Config(store) { now }
        assertEquals(253, reopened.keyIdentity.scanCode)
        assertEquals(2, reopened.keyIdentity.deviceId)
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
        assertEquals(1439, c.settings().rearStartMinutes)
        assertFalse(c.settings().consumeKey)
    }

    @Test
    fun saveWritesLiteralStoreKeys() {
        // Pin the on-disk key names: a typo in the schema registry would
        // round-trip cleanly through save+settings yet strand data
        // written by older builds under the real keys.
        val batchStore = InMemoryStore()
        val c = Config(batchStore) { now }

        c.save(Settings.defaults().copy(paymentGuardApps = setOf("com.bank", "com.wallet")))

        assertEquals(true, batchStore.values["consume_key"])
        assertEquals(true, batchStore.values["camera_shutter_mode"])
        assertEquals(false, batchStore.values["gestures_enabled"])
        assertEquals(15, batchStore.values["battery_guard_percent"])
        assertEquals(false, batchStore.values["payment_guard"])
        // Apps join format is part of the stored schema.
        assertEquals(
            setOf("com.bank", "com.wallet"),
            (batchStore.values["payment_guard_apps"] as String).split(",").toSet(),
        )
        assertEquals(false, batchStore.values["rear_matrix_display"])
        assertEquals(540, batchStore.values["rear_start_minutes"])
    }

    @Test
    fun setPausedForPaymentWritesOneAtomicBatch() {
        val batchStore = InMemoryStore()
        val c = Config(batchStore) { now }

        c.setPausedForPayment(paused = true, atMs = 1234L)

        assertEquals(1, batchStore.putAllCalls)
        assertTrue(c.pausedForPayment)
        assertEquals(1234L, c.pausedForPaymentAt)
        assertEquals(true, batchStore.values["key_paused_for_payment"])
        assertEquals(1234L, batchStore.values["key_paused_for_payment_at"])

        c.setPausedForPayment(paused = false, atMs = 0L)

        assertEquals(2, batchStore.putAllCalls)
        assertFalse(c.pausedForPayment)
        assertEquals(0L, c.pausedForPaymentAt)
    }

    @Test
    fun setActionRecoversFromCorruptStoredJson() {
        store.put("actions", "{corrupt-not-json")

        config.setAction(Trigger.KEY_SINGLE, ActionSpec(ActionType.CAMERA))

        assertEquals(ActionType.CAMERA, config.actionFor(Trigger.KEY_SINGLE).type)
        // Untouched triggers fall back to defaults (KEY_DOUBLE = torch).
        assertEquals(ActionType.TORCH, config.actionFor(Trigger.KEY_DOUBLE).type)
    }
}
