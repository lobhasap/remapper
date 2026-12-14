package dev.lobha.remapper.service

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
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
 * The cached battery pair (level percent + saver flag) read as one
 * coherent snapshot. Results are cached for [CACHE_MS] so one key
 * event's several reads (service, runtime, rear gate) cost one
 * sticky-broadcast binder call instead of many; [invalidate] forces
 * a fresh read (the gesture service signals it on battery and
 * power-saver broadcasts — the cache obligation now lives here,
 * with the read that owns it, instead of leaking to callers).
 * The rear player's per-frame gate rides the same window for
 * mid-animation clears when the battery guard engages.
 */
internal class BatteryPairReader(
    private val readBoth: (Context) -> Pair<Int, Boolean>,
    private val clockMs: () -> Long = { SystemClock.uptimeMillis() },
) {

    @Volatile private var cachedLevel: Int? = null
    @Volatile private var cachedSaver: Boolean? = null
    @Volatile private var cachedAtMs: Long = 0L

    fun pair(context: Context): Pair<Int, Boolean> =
        freshCache() ?: readBoth(context).also { storeCache(it) }

    fun levelPercent(context: Context): Int = pair(context).first

    fun saverOn(context: Context): Boolean = pair(context).second

    /** Drops the cache; the next read goes back to the system. */
    fun invalidate() {
        cachedLevel = null
        cachedSaver = null
    }

    private fun freshCache(): Pair<Int, Boolean>? {
        val level = cachedLevel ?: return null
        val saver = cachedSaver ?: return null
        if (clockMs() - cachedAtMs >= CACHE_MS) return null
        return level to saver
    }

    private fun storeCache(pair: Pair<Int, Boolean>) {
        cachedLevel = pair.first
        cachedSaver = pair.second
        cachedAtMs = clockMs()
    }

    private companion object {
        const val CACHE_MS = 2_000L
    }
}

/**
 * The single Android-side reader of guard signals. Every adapter
 * (key-press capture, gesture pause, runtime dispatch, rear gate)
 * reads through here, so keyguard null-handling and the battery
 * pair read exist exactly once.
 */
internal object GuardSignalReader {

    /** The owned battery-pair cache; receivers signal re-reads via [invalidateBatteryCache]. */
    internal val batteryPairs = BatteryPairReader(readBoth = { context -> readBatteryPair(context) })

    fun read(context: Context, config: Config): GuardSignals {
        val (levelPercent, saverOn) = batteryPairs.pair(context)
        return GuardSignals(
            settings = config.settings(),
            locked = isLocked(context),
            levelPercent = levelPercent,
            saverOn = saverOn,
        )
    }

    fun isLocked(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    /** Signals that the next battery read must go back to the system. */
    fun invalidateBatteryCache() = batteryPairs.invalidate()

    /**
     * Reads the battery pair from the sticky broadcast + power manager.
     * Level is -1 when the device cannot report it (the guard treats
     * unreadable level as never pausing on its own).
     */
    private fun readBatteryPair(context: Context): Pair<Int, Boolean> {
        val intent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        )
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level < 0 || scale <= 0) -1 else level * 100 / scale
        val saver = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        return percent to saver
    }
}
