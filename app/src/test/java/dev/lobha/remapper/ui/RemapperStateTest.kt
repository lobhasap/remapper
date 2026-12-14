package dev.lobha.remapper.ui

import dev.lobha.remapper.ActionParams
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.Config
import dev.lobha.remapper.FakeKeyValueStore
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.service.ProcessReconciler
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemapperStateTest {

    private fun settings(
        consumeKey: Boolean = true,
        cameraShutter: Boolean = true,
        gesturesEnabled: Boolean = false,
        onlyWhenUnlocked: Boolean = false,
        ignoreGesturesWhenLocked: Boolean = false,
        ignoreCameraWhenLocked: Boolean = false,
        batteryGuard: Boolean = false,
        batteryGuardPercent: Int = 15,
        batteryGuardSaver: Boolean = true,
        hapticStrength: Int = 2,
        chopSensitivity: Float = 1f,
        twistSensitivity: Float = 1f,
        keepAccessibility: Boolean = false,
        paymentGuard: Boolean = false,
        paymentGuardApps: Set<String> = emptySet(),
    ) = Settings.defaults().copy(
        consumeKey = consumeKey,
        cameraShutter = cameraShutter,
        gesturesEnabled = gesturesEnabled,
        onlyWhenUnlocked = onlyWhenUnlocked,
        ignoreGesturesWhenLocked = ignoreGesturesWhenLocked,
        ignoreCameraWhenLocked = ignoreCameraWhenLocked,
        batteryGuard = batteryGuard,
        batteryGuardPercent = batteryGuardPercent,
        batteryGuardSaver = batteryGuardSaver,
        hapticStrength = hapticStrength,
        chopSensitivity = chopSensitivity,
        twistSensitivity = twistSensitivity,
        keepAccessibility = keepAccessibility,
        paymentGuard = paymentGuard,
        paymentGuardApps = paymentGuardApps,
    )

    /**
     * Test harness over a real [Config] on the shared in-memory store:
     * seeds settings/scan/actions exactly as the old fake did (KEY_DOUBLE
     * torched, everything else Do nothing) so state tests exercise the
     * production persistence path instead of a parallel fake.
     */
    private class FakeStore(settings: Settings, scan: Int = 250) {
        val config = Config(FakeKeyValueStore()) { 0L }.apply {
            save(settings)
            keyIdentity.onLearned(scan, 0)
            Trigger.entries.forEach { trigger ->
                setAction(
                    trigger,
                    if (trigger == Trigger.KEY_DOUBLE) ActionSpec(ActionType.TORCH) else ActionSpec(),
                )
            }
        }

        var stored: Settings
            get() = config.settings()
            set(value) {
                config.save(value)
            }

        var scan: Int
            get() = config.keyIdentity.scanCode
            set(value) {
                config.keyIdentity.onLearned(value, config.keyIdentity.deviceId)
            }

        var learning: Boolean
            get() = config.keyIdentity.isLearning
            set(value) {
                if (value) {
                    config.keyIdentity.startLearning()
                } else {
                    config.keyIdentity.onLearned(config.keyIdentity.scanCode, config.keyIdentity.deviceId)
                }
            }

        val actions: Map<Trigger, ActionSpec>
            get() = Trigger.entries.associateWith { config.actionFor(it) }

        fun scanCode(): Int = config.keyIdentity.scanCode
    }

    /** Records the gesture lambda-port calls the state holder makes. */
    private class GestureRecorder {
        val syncs = mutableListOf<Boolean>()
        var sensitivity: Pair<Float, Float>? = null
        var guardRefreshes = 0
        var sensorRefreshes = 0
    }

    private fun state(
        store: FakeStore = FakeStore(settings()),
        gestures: GestureRecorder = GestureRecorder(),
        accessibility: () -> Boolean = { true },
        togglePaymentsPort: () -> Boolean = { false },
        previewRearPort: () -> Unit = {},
        detectPaymentAppsPort: () -> Set<String> = { emptySet() },
    ) = RemapperState(
        store.config,
        reconciler = ProcessReconciler(
            restoreAccessibility = { false },
            reconcilePaused = {},
            gesturesEnabledPref = { store.config.settings().gesturesEnabled },
            applyGestures = { gestures.syncs += it },
        ),
        updateSensitivityPort = { chop, twist -> gestures.sensitivity = chop to twist },
        refreshGestureGuardPort = { gestures.guardRefreshes++ },
        refreshSensorsPort = { gestures.sensorRefreshes++ },
        accessibilityEnabled = accessibility,
        togglePaymentsPort = togglePaymentsPort,
        previewRearPort = previewRearPort,
        detectPaymentAppsPort = detectPaymentAppsPort,
    ) to gestures

    @Test
    fun loadsSettingsActionsAndScanCode() {
        val store = FakeStore(settings(consumeKey = false), scan = 251)
        val (state, _) = state(store)

        assertFalse(state.settings.value.consumeKey)
        assertEquals(251, state.scanCode.value)
        assertEquals(ActionType.TORCH, state.actions.value[Trigger.KEY_DOUBLE]?.type)
        assertTrue(state.accessibilityOn.value)
    }

    @Test
    fun batteryGuardSettersRefreshRunningService() {
        val (state, gestures) = state()
        // Percent drags are transient until persistSliders() on release.
        state.setBatteryGuardPercent(25)
        assertEquals(0, gestures.guardRefreshes)
        state.persistSliders()
        assertEquals(1, gestures.guardRefreshes)
        state.setBatteryGuard(true)
        assertEquals(2, gestures.guardRefreshes)
        state.setBatteryGuardSaver(false)
        assertEquals(3, gestures.guardRefreshes)
    }

    @Test
    fun learnedKeyUpdatesScanCodeAndClearsLearning() {
        val store = FakeStore(settings())
        val (state, _) = state(store)
        state.startLearning()
        assertTrue(state.learning.value)

        // The service persists through its own identity instance over
        // the same store; the state holder re-syncs from the verdict.
        store.config.keyIdentity.onLearned(250, 7)
        state.onKeyLearned()

        assertEquals(250, state.scanCode.value)
        assertFalse(state.learning.value)
        assertEquals(null, state.learningRemainingMs())
    }

    @Test
    fun learningRemainingMsTracksArmedWindow() {
        val (state, _) = state()
        assertEquals(null, state.learningRemainingMs())

        state.startLearning()
        // FakeStore clock is pinned at 0, so the full window remains.
        assertEquals(20_000L, state.learningRemainingMs())
    }

    @Test
    fun enablingGesturesPersistsAndStarts() {
        val (state, gestures) = state()
        state.setGesturesEnabled(true)

        assertTrue(state.settings.value.gesturesEnabled)
        assertEquals(listOf(true), gestures.syncs)
    }

    @Test
    fun disablingGesturesPersistsAndStops() {
        val (state, gestures) = state()
        state.setGesturesEnabled(true)
        state.setGesturesEnabled(false)

        assertFalse(state.settings.value.gesturesEnabled)
        assertEquals(listOf(true, false), gestures.syncs)
    }

    @Test
    fun chopSensitivityPushesBothValues() {
        val (state, gestures) = state()
        state.setChopSensitivity(1.4f)

        assertEquals(1.4f, state.settings.value.chopSensitivity)
        assertEquals(1.4f to 1f, gestures.sensitivity)
    }

    @Test
    fun twistSensitivityPushesBothValues() {
        val (state, gestures) = state()
        state.setTwistSensitivity(0.8f)

        assertEquals(0.8f, state.settings.value.twistSensitivity)
        assertEquals(1f to 0.8f, gestures.sensitivity)
    }

    @Test
    fun hapticStrengthIsClamped() {
        val (state, _) = state()
        state.setHapticStrength(9)
        assertEquals(3, state.settings.value.hapticStrength)
        state.setHapticStrength(-2)
        assertEquals(0, state.settings.value.hapticStrength)
    }

    @Test
    fun setActionUpdatesSnapshotAndStore() {
        val store = FakeStore(settings())
        val (state, _) = state(store)
        val spec = ActionSpec(ActionType.OPEN_APP, ActionParams.App("com.example", "Example"))

        state.setAction(Trigger.KEY_SINGLE, spec)

        assertEquals(spec, state.actions.value[Trigger.KEY_SINGLE])
        assertEquals(spec, store.actions[Trigger.KEY_SINGLE])
    }

    @Test
    fun resetActionsReloadsDefaults() {
        val store = FakeStore(settings())
        val (state, _) = state(store)
        state.setAction(Trigger.KEY_SINGLE, ActionSpec(ActionType.CAMERA))

        state.resetActions()

        assertEquals(ActionSpec(), state.actions.value[Trigger.KEY_SINGLE])
        assertEquals(ActionType.TORCH, state.actions.value[Trigger.KEY_DOUBLE]?.type)
    }

    @Test
    fun refreshPicksUpExternalChanges() {
        val store = FakeStore(settings())
        var accessibility = false
        val (state, _) = state(store, accessibility = { accessibility })

        store.stored = settings(onlyWhenUnlocked = true, hapticStrength = 3)
        store.scan = 260
        store.learning = true
        accessibility = true
        state.refresh()

        assertTrue(state.settings.value.onlyWhenUnlocked)
        assertEquals(3, state.settings.value.hapticStrength)
        assertEquals(260, state.scanCode.value)
        assertTrue(state.learning.value)
        assertTrue(state.accessibilityOn.value)
    }

    @Test
    fun refreshSyncsGesturesWithThePreference() {
        val store = FakeStore(settings(gesturesEnabled = true))
        val (state, gestures) = state(store)

        state.refresh()

        assertEquals(listOf(true), gestures.syncs)
    }

    @Test
    fun refreshStopsGesturesWhenThePreferenceIsOff() {
        val (state, gestures) = state()

        state.refresh()

        assertEquals(listOf(false), gestures.syncs)
    }

    @Test
    fun savesNeverClobberTheLearnedScanCode() {
        val store = FakeStore(settings(), scan = 250)
        val (state, _) = state(store)

        store.scan = 253 // the service learned a new code in the background
        state.setConsumeKey(false)

        // Settings has no scan code field, so a save cannot overwrite it.
        assertEquals(253, store.scanCode())
    }

    @Test
    fun startLearningPersistsAndFlipsSnapshot() {
        val store = FakeStore(settings())
        val (state, _) = state(store)

        state.startLearning()

        assertTrue(store.learning)
        assertTrue(state.learning.value)
    }

    @Test
    fun keepAccessibilityIsPersisted() {
        val (state, _) = state()

        state.setKeepAccessibility(true)

        assertTrue(state.settings.value.keepAccessibility)
    }

    @Test
    fun lockGuardsPersist() {
        val store = FakeStore(settings())
        val (state, _) = state(store)

        state.setIgnoreGesturesWhenLocked(true)
        state.setIgnoreCameraWhenLocked(true)

        assertTrue(state.settings.value.ignoreGesturesWhenLocked)
        assertTrue(state.settings.value.ignoreCameraWhenLocked)
        assertTrue(store.stored.ignoreGesturesWhenLocked)
        assertTrue(store.stored.ignoreCameraWhenLocked)
    }

    @Test
    fun batteryGuardPersistsAndClampsTheLimit() {
        val store = FakeStore(settings())
        val (state, _) = state(store)

        state.setBatteryGuard(true)
        state.setBatteryGuardSaver(false)
        state.setBatteryGuardPercent(0)

        assertTrue(state.settings.value.batteryGuard)
        assertFalse(state.settings.value.batteryGuardSaver)
        assertEquals(1, state.settings.value.batteryGuardPercent)
        assertTrue(store.stored.batteryGuard)

        state.setBatteryGuardPercent(99)
        state.persistSliders()
        assertEquals(50, store.stored.batteryGuardPercent)
    }

    @Test
    fun paymentGuardAndWatchAppsPersist() {
        val store = FakeStore(settings())
        val (state, _) = state(store)

        state.setPaymentGuard(true)
        state.addWatchPackage("com.example.bank")
        state.addWatchPackage("com.example.bank")

        assertTrue(state.settings.value.paymentGuard)
        assertEquals(setOf("com.example.bank"), state.settings.value.paymentGuardApps)
        assertTrue(store.stored.paymentGuard)
        assertEquals(setOf("com.example.bank"), store.stored.paymentGuardApps)

        state.removeWatchPackage("com.example.bank")
        assertEquals(emptySet<String>(), store.stored.paymentGuardApps)
    }

    @Test
    fun autoAddWatchPackagesUnionsWithoutDuplicates() {
        val store = FakeStore(settings(paymentGuardApps = setOf("com.example.bank")))
        val (state, _) = state(store)

        state.addWatchPackages(setOf("com.example.bank", "com.example.upi"))

        assertEquals(
            setOf("com.example.bank", "com.example.upi"),
            state.settings.value.paymentGuardApps,
        )
        assertEquals(
            setOf("com.example.bank", "com.example.upi"),
            store.stored.paymentGuardApps,
        )
    }

    @Test
    fun refreshReReadsCapabilitiesThroughTheReader() {
        var probeResult = AndroidCapabilities(
            dndAccess = false,
            canWriteSettings = false,
            usageAccess = false,
            packages = PackageStates(
                space = PackageState.ENABLED,
                recorder = PackageState.DISABLED,
            ),
        )
        val store = FakeStore(settings())
        val (state, _) = RemapperState(
            store.config,
            reconciler = ProcessReconciler({ false }, {}, { false }, {}),
            updateSensitivityPort = { _, _ -> },
            refreshGestureGuardPort = {},
            refreshSensorsPort = {},
            accessibilityEnabled = { true },
            capabilitiesReader = { probeResult },
        ) to GestureRecorder()

        assertFalse(state.capabilities.value.dndAccess)

        probeResult = probeResult.copy(dndAccess = true, canWriteSettings = true)
        state.refresh()

        assertTrue(state.capabilities.value.dndAccess)
        assertTrue(state.capabilities.value.canWriteSettings)
    }

    @Test
    fun autoAddOutcomeMessagesCoverAllBranches() {
        val store = FakeStore(settings(paymentGuardApps = setOf("com.example.bank")))
        val (state, _) = state(store)

        assertEquals(
            "No payment apps found on this phone",
            state.autoAddPaymentApps(emptySet()),
        )
        assertEquals(
            setOf("com.example.bank"),
            store.stored.paymentGuardApps,
        )

        assertEquals(
            "All 1 payment app(s) already in the list",
            state.autoAddPaymentApps(setOf("com.example.bank")),
        )

        assertEquals(
            "Added 1 payment app(s) from this phone",
            state.autoAddPaymentApps(setOf("com.example.bank", "com.example.upi")),
        )
        assertEquals(
            setOf("com.example.bank", "com.example.upi"),
            state.settings.value.paymentGuardApps,
        )
        assertEquals(
            setOf("com.example.bank", "com.example.upi"),
            store.stored.paymentGuardApps,
        )
    }

    @Test
    fun togglePaymentsRunsPortThenRefreshesAccessibilityState() {
        var enabled = true
        val (state, _) = state(
            accessibility = { enabled },
            togglePaymentsPort = {
                enabled = false
                true
            },
        )

        assertTrue(state.togglePayments())
        assertFalse(state.accessibilityOn.value)
    }

    @Test
    fun togglePaymentsUnhandledPropagatesFalse() {
        val (state, _) = state(togglePaymentsPort = { false })
        assertFalse(state.togglePayments())
    }

    @Test
    fun previewRearDelegatesToPort() {
        var previews = 0
        val (state, _) = state(previewRearPort = { previews++ })

        state.previewRear()

        assertEquals(1, previews)
    }

    @Test
    fun autoAddDetectedUsesDetectorPortEndToEnd() {
        val store = FakeStore(settings(paymentGuardApps = setOf("com.example.bank")))
        val (state, _) = state(
            store = store,
            detectPaymentAppsPort = { setOf("com.example.bank", "com.example.upi") },
        )

        assertEquals(
            "Added 1 payment app(s) from this phone",
            state.autoAddDetectedPaymentApps(),
        )
        assertEquals(
            setOf("com.example.bank", "com.example.upi"),
            store.stored.paymentGuardApps,
        )
    }
}
