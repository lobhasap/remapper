package dev.lobha.remapper.ui

import android.content.Context
import dev.lobha.remapper.service.GestureLifecycle
import dev.lobha.remapper.service.AppRuntime
import dev.lobha.remapper.service.GestureService
import kotlinx.coroutines.flow.StateFlow

/** Gesture adapter over the foreground sensor service. */
class AndroidGestureControl(private val context: Context) : GestureControl {

    override val running: StateFlow<Boolean> = AppRuntime.instance.gesturesRunning

    override fun sync(enabled: Boolean) = GestureLifecycle.apply(context, enabled)

    override fun updateSensitivity(chop: Float, twist: Float) =
        GestureService.updateSensitivity(chop, twist)

    override fun refreshGestureGuard() = GestureService.refreshBatteryGuard()

    override fun refreshSensors() = GestureService.reregisterSensors()
}
