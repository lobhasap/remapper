package dev.lobha.remapper.ui

import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.Config
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single source of truth for the screen: the settings snapshot, the action map,
 * learning mode, the key's scan code and the live gesture status.
 *
 * The interface is a handful of setters and one refresh; persistence and service
 * calls happen behind it, so the whole screen can run on the JVM with fakes.
 */
class RemapperState(
    private val config: Config,
    /** Starts or stops the gesture listener so it matches [enabled]. */
    private val syncGestures: (Boolean) -> Unit,
    private val updateSensitivityPort: (Float, Float) -> Unit,
    /** Re-evaluates the battery guard in the running listener (settings changed in UI). */
    private val refreshGestureGuardPort: () -> Unit,
    /** Re-registers exactly the sensors the current mappings/sequences need. */
    private val refreshSensorsPort: () -> Unit,
    private val accessibilityEnabled: () -> Boolean,
    private val capabilitiesReader: () -> AndroidCapabilities = {
        AndroidCapabilities(
            dndAccess = false,
            canWriteSettings = false,
            usageAccess = false,
            packages = PackageStates(
                space = PackageState.NOT_INSTALLED,
                recorder = PackageState.NOT_INSTALLED,
            ),
        )
    },
    private val togglePaymentsPort: () -> Boolean = { false },
    private val previewRearPort: () -> Unit = {},
    private val detectPaymentAppsPort: () -> Set<String> = { emptySet() },
) {
    private val _settings = MutableStateFlow(config.settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _gesturesEnabled = MutableStateFlow(_settings.value.gesturesEnabled)
    val gesturesEnabled: StateFlow<Boolean> = _gesturesEnabled.asStateFlow()

    /** Last settings snapshot actually written to storage; slider flushes diff against it. */
    private var lastPersisted: Settings = _settings.value

    private fun setSettings(next: Settings) {
        _settings.value = next
        _gesturesEnabled.value = next.gesturesEnabled
    }

    private val _actions = MutableStateFlow(Trigger.entries.associateWith(config::actionFor))
    val actions: StateFlow<Map<Trigger, ActionSpec>> = _actions.asStateFlow()

    private val _sequences = MutableStateFlow(config.customSequences())
    val sequences: StateFlow<List<CustomSequence>> = _sequences.asStateFlow()

    private val _scanCode = MutableStateFlow(config.scanCode)
    val scanCode: StateFlow<Int> = _scanCode.asStateFlow()

    private val _learning = MutableStateFlow(config.learning)
    val learning: StateFlow<Boolean> = _learning.asStateFlow()

    private val _accessibilityOn = MutableStateFlow(accessibilityEnabled())
    val accessibilityOn: StateFlow<Boolean> = _accessibilityOn.asStateFlow()

    private val _capabilities = MutableStateFlow(capabilitiesReader())
    val capabilities: StateFlow<AndroidCapabilities> = _capabilities.asStateFlow()

    /**
     * Re-reads everything that can change while the app is in the background
     * (settings, scan code, accessibility state, Android capabilities) and
     * reconciles the gesture listener with the stored preference. This is the
     * one refresh seam: lifecycle resume and the payments toggle both call it.
     */
    fun refresh() {
        setSettings(config.settings())
        lastPersisted = _settings.value
        _scanCode.value = config.scanCode
        _learning.value = config.learning
        _accessibilityOn.value = accessibilityEnabled()
        _capabilities.value = capabilitiesReader()
        _sequences.value = config.customSequences()

        val current = _settings.value
        syncGestures(current.gesturesEnabled)
    }

    fun setConsumeKey(value: Boolean) = update { it.copy(consumeKey = value) }

    fun setCameraShutter(value: Boolean) = update { it.copy(cameraShutter = value) }

    fun setGesturesEnabled(enabled: Boolean) {
        update { it.copy(gesturesEnabled = enabled) }
    }

    fun setOnlyWhenUnlocked(value: Boolean) = update { it.copy(onlyWhenUnlocked = value) }

    fun setIgnoreGesturesWhenLocked(value: Boolean) =
        update { it.copy(ignoreGesturesWhenLocked = value) }

    fun setIgnoreCameraWhenLocked(value: Boolean) =
        update { it.copy(ignoreCameraWhenLocked = value) }

    fun setBatteryGuard(value: Boolean) {
        update { it.copy(batteryGuard = value) }
    }

    fun setBatteryGuardPercent(value: Int) {
        // Transient while dragging; persistSliders() writes + refreshes on release.
        update(persist = false) { it.copy(batteryGuardPercent = value) }
    }

    fun setBatteryGuardSaver(value: Boolean) {
        update { it.copy(batteryGuardSaver = value) }
    }

    fun setKeepAccessibility(value: Boolean) = update { it.copy(keepAccessibility = value) }

    fun setPaymentGuard(value: Boolean) = update { it.copy(paymentGuard = value) }

    fun addWatchPackage(pkg: String) =
        update { it.copy(paymentGuardApps = it.paymentGuardApps + pkg) }

    fun addWatchPackages(pkgs: Set<String>) =
        update { it.copy(paymentGuardApps = it.paymentGuardApps + pkgs) }

    /**
     * Auto-add outcome: unions [found] into the watch list and returns the
     * message for the section to display — the whole decision (detected set
     * diff + wording) lives here, testable on the JVM.
     */
    fun autoAddPaymentApps(found: Set<String>): String {
        val added = found - _settings.value.paymentGuardApps
        update { it.copy(paymentGuardApps = it.paymentGuardApps + found) }
        return when {
            found.isEmpty() -> "No payment apps found on this phone"
            added.isEmpty() -> "All ${found.size} payment app(s) already in the list"
            else -> "Added ${added.size} payment app(s) from this phone"
        }
    }

    /** Toggle for payments: runs the keeper port, then refreshes so accessibility state is current either way. */
    fun togglePayments(): Boolean {
        val handled = togglePaymentsPort()
        refresh()
        return handled
    }

    /** Flashes the rear-panel preview (explicit user test in Feel). */
    fun previewRear() = previewRearPort()

    /** Detects installed payment apps via the port, then unions and reports via [autoAddPaymentApps]. */
    fun autoAddDetectedPaymentApps(): String = autoAddPaymentApps(detectPaymentAppsPort())

    fun removeWatchPackage(pkg: String) =
        update { it.copy(paymentGuardApps = it.paymentGuardApps - pkg) }

    fun setRearMatrixDisplay(value: Boolean) = update { it.copy(rearMatrixDisplay = value) }

    fun setRearScheduleEnabled(value: Boolean) = update { it.copy(rearScheduleEnabled = value) }

    fun setRearStartMinutes(value: Int) = update { it.copy(rearStartMinutes = value) }

    fun setRearEndMinutes(value: Int) = update { it.copy(rearEndMinutes = value) }

    fun setHapticStrength(value: Int) =
        update { it.copy(hapticStrength = value) }

    fun setChopSensitivity(value: Float) {
        update(persist = false) { it.copy(chopSensitivity = value) }
        updateSensitivityPort(value, _settings.value.twistSensitivity)
    }

    fun setTwistSensitivity(value: Float) {
        update(persist = false) { it.copy(twistSensitivity = value) }
        updateSensitivityPort(_settings.value.chopSensitivity, value)
    }

    fun setAction(trigger: Trigger, spec: ActionSpec) {
        config.setAction(trigger, spec)
        _actions.value = _actions.value + (trigger to spec)
        refreshSensorsPort()
    }

    fun resetActions() {
        config.resetActions()
        _actions.value = Trigger.entries.associateWith(config::actionFor)
        refreshSensorsPort()
    }

    fun upsertSequence(seq: CustomSequence) {
        val current = _sequences.value
        val index = current.indexOfFirst { it.id == seq.id }
        val next = if (index >= 0) {
            current.toMutableList().also { it[index] = seq }
        } else {
            current + seq
        }
        _sequences.value = next
        config.saveCustomSequences(next)
        refreshSensorsPort()
    }

    fun deleteSequence(id: String) {
        val next = _sequences.value.filter { it.id != id }
        _sequences.value = next
        config.saveCustomSequences(next)
        refreshSensorsPort()
    }

    fun startLearning() {
        config.learning = true
        _learning.value = true
    }

    /** Service learned a key while the panel was open: reflect it immediately. */
    fun onKeyLearned(scanCode: Int) {
        _scanCode.value = scanCode
        _learning.value = false
    }

    private fun update(persist: Boolean = true, change: (Settings) -> Settings) {
        val previous = _settings.value
        val next = change(previous).normalized()
        setSettings(next)
        if (persist) {
            config.save(next)
            applyGestureEffects(previous, next)
            lastPersisted = next
        }
    }

    /**
     * The gesture side-effects of a persisted settings change, computed
     * in one place from the diff: toggling the listener syncs it, and
     * battery-guard field changes re-evaluate the running listener's
     * guard. Transient (unpersisted) edits skip this until
     * [persistSliders] flushes them, diffed against [lastPersisted].
     */
    private fun applyGestureEffects(previous: Settings, next: Settings) {
        if (previous.gesturesEnabled != next.gesturesEnabled) {
            syncGestures(next.gesturesEnabled)
        }
        if (previous.batteryGuard != next.batteryGuard ||
            previous.batteryGuardSaver != next.batteryGuardSaver ||
            previous.batteryGuardPercent != next.batteryGuardPercent
        ) {
            refreshGestureGuardPort()
        }
    }

    /**
     * Persists slider edits made during a drag (which update memory only) and
     * re-evaluates the battery guard in the running listener. Called from
     * slider onValueChangeFinished, so a drag writes once, not per frame.
     */
    fun persistSliders() {
        val current = _settings.value
        config.save(current)
        applyGestureEffects(lastPersisted, current)
        lastPersisted = current
    }
}
