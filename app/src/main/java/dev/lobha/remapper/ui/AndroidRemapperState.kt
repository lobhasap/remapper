package dev.lobha.remapper.ui

import android.content.Context
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.Config
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.service.GestureLifecycle
import dev.lobha.remapper.service.AppRuntime
import dev.lobha.remapper.service.GestureService
import kotlinx.coroutines.flow.StateFlow

/** Settings adapter over the app's SharedPreferences-backed [Config]. */
class ConfigSettingsStore(private val config: Config) : SettingsStore {

    override fun load() = config.settings()

    override fun save(settings: Settings) = config.save(settings)

    override fun scanCode(): Int = config.scanCode

    override var learning: Boolean
        get() = config.learning
        set(value) {
            config.learning = value
        }

    override fun actionFor(trigger: Trigger): ActionSpec = config.actionFor(trigger)

    override fun setAction(trigger: Trigger, spec: ActionSpec) = config.setAction(trigger, spec)

    override fun resetActions() = config.resetActions()

    override fun sequences(): List<CustomSequence> = config.customSequences()

    override fun saveSequences(sequences: List<CustomSequence>) = config.saveCustomSequences(sequences)
}

/** Gesture adapter over the foreground sensor service. */
class AndroidGestureControl(private val context: Context) : GestureControl {

    override val running: StateFlow<Boolean> = AppRuntime.instance.gesturesRunning

    override fun sync(enabled: Boolean) = GestureLifecycle.apply(context, enabled)

    override fun updateSensitivity(chop: Float, twist: Float) =
        GestureService.updateSensitivity(chop, twist)

    override fun refreshGestureGuard() = GestureService.refreshBatteryGuard()

    override fun refreshSensors() = GestureService.reregisterSensors()
}
