package dev.lobha.remapper.ui

import android.content.Context
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.Config
import dev.lobha.remapper.Events
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.service.GestureLifecycle
import dev.lobha.remapper.service.GestureService
import kotlinx.coroutines.flow.StateFlow

/** Settings adapter over the app's SharedPreferences-backed [Config]. */
class ConfigSettingsStore(private val config: Config) : SettingsStore {

    override fun load() = Settings(
        consumeKey = config.consumeKey,
        cameraShutter = config.cameraShutterMode,
        gesturesEnabled = config.gesturesEnabled,
        onlyWhenUnlocked = config.onlyWhenUnlocked,
        hapticStrength = config.hapticStrength,
        chopSensitivity = config.chopSensitivity,
        twistSensitivity = config.twistSensitivity,
        keepAccessibility = config.keepAccessibility,
    )

    override fun save(settings: Settings) {
        config.consumeKey = settings.consumeKey
        config.cameraShutterMode = settings.cameraShutter
        config.gesturesEnabled = settings.gesturesEnabled
        config.onlyWhenUnlocked = settings.onlyWhenUnlocked
        config.hapticStrength = settings.hapticStrength
        config.chopSensitivity = settings.chopSensitivity
        config.twistSensitivity = settings.twistSensitivity
        config.keepAccessibility = settings.keepAccessibility
    }

    override fun scanCode(): Int = config.scanCode

    override var learning: Boolean
        get() = config.learning
        set(value) {
            config.learning = value
        }

    override fun actionFor(trigger: Trigger): ActionSpec = config.actionFor(trigger)

    override fun setAction(trigger: Trigger, spec: ActionSpec) = config.setAction(trigger, spec)

    override fun resetActions() = config.resetActions()
}

/** Gesture adapter over the foreground sensor service. */
class AndroidGestureControl(private val context: Context) : GestureControl {

    override val running: StateFlow<Boolean> = Events.gesturesRunning

    override fun sync(enabled: Boolean) = GestureLifecycle.apply(context, enabled)

    override fun updateSensitivity(chop: Float, twist: Float) =
        GestureService.updateSensitivity(chop, twist)
}
