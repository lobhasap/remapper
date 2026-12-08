package dev.lobha.remapper.service

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager

/** Reads the two Android signals the battery guard cares about. */
object BatteryStatus {

    /**
     * Battery percentage, or -1 when the device cannot report it. Reads the
     * sticky [Intent.ACTION_BATTERY_CHANGED] broadcast so it matches exactly
     * what the receiver sees (and reacts to level overrides in tests).
     */
    fun levelPercent(context: Context): Int {
        val intent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        ) ?: return -1
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return -1
        return level * 100 / scale
    }

    fun saverOn(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
}
