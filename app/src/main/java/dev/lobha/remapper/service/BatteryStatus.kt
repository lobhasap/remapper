package dev.lobha.remapper.service

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock

/**
 * Reads the two Android signals the battery guard cares about. Results are
 * cached for [CACHE_MS] so one key event's several reads (service, runtime,
 * rear gate) cost one sticky-broadcast binder call instead of many.
 * [invalidate] forces a fresh read (the gesture service calls it on battery
 * and power-saver broadcasts).
 */
object BatteryStatus {

    private const val CACHE_MS = 2_000L

    @Volatile private var cachedLevel: Int? = null
    @Volatile private var cachedSaver: Boolean? = null
    @Volatile private var cachedAtMs: Long = 0L

    /**
     * Battery percentage, or -1 when the device cannot report it. Reads the
     * sticky [Intent.ACTION_BATTERY_CHANGED] broadcast so it matches exactly
     * what the receiver sees (and reacts to level overrides in tests).
     */
    fun levelPercent(context: Context): Int =
        freshCache()?.first ?: readBoth(context).also { storeCache(it) }.first

    fun saverOn(context: Context): Boolean =
        freshCache()?.second ?: readBoth(context).also { storeCache(it) }.second

    /** Drops the cache; the next read goes back to the system. */
    fun invalidate() {
        cachedLevel = null
        cachedSaver = null
    }

    private fun freshCache(): Pair<Int, Boolean>? {
        val level = cachedLevel ?: return null
        val saver = cachedSaver ?: return null
        if (SystemClock.uptimeMillis() - cachedAtMs >= CACHE_MS) return null
        return level to saver
    }

    private fun storeCache(pair: Pair<Int, Boolean>) {
        cachedLevel = pair.first
        cachedSaver = pair.second
        cachedAtMs = SystemClock.uptimeMillis()
    }

    private fun readBoth(context: Context): Pair<Int, Boolean> {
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
