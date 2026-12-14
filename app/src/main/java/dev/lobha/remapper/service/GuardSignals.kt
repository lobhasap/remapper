package dev.lobha.remapper.service

import android.app.KeyguardManager
import android.content.Context
import dev.lobha.remapper.Config
import dev.lobha.remapper.Settings

/**
 * The one guard-signal snapshot: settings + lock state + battery
 * level/saver as read for a single event. Replaces the three
 * per-module shapes (publish context, pause signals, trigger
 * environment) that each re-assembled the same four reads at their
 * own site. Downstream work (guards, rear gate, sequence outputs,
 * pause verdict) consumes this snapshot instead of re-reading
 * Context, so one event is decided from one coherent read.
 */
internal data class GuardSignals(
    val settings: Settings,
    val locked: Boolean,
    val levelPercent: Int,
    val saverOn: Boolean,
)

/**
 * The single Android-side reader of guard signals. Every adapter
 * (key-press capture, gesture pause, runtime dispatch, rear gate)
 * reads through here, so keyguard null-handling and the battery
 * reads exist exactly once.
 */
internal object GuardSignalReader {

    fun read(context: Context, config: Config): GuardSignals = GuardSignals(
        settings = config.settings(),
        locked = isLocked(context),
        levelPercent = BatteryStatus.levelPercent(context),
        saverOn = BatteryStatus.saverOn(context),
    )

    fun isLocked(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
}
