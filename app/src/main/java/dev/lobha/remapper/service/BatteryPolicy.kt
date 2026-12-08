package dev.lobha.remapper.service

import dev.lobha.remapper.Settings

/**
 * The battery policy, kept free of Android types so it is unit-tested. The
 * remapper pauses at or below the chosen percentage, and optionally whenever
 * Android Battery Saver is on.
 */
object BatteryPolicy {

    const val MIN_PERCENT = 1
    const val MAX_PERCENT = 50
    const val DEFAULT_PERCENT = 15

    fun paused(settings: Settings, levelPercent: Int, saverOn: Boolean): Boolean {
        if (!settings.batteryGuard) return false
        if (settings.batteryGuardSaver && saverOn) return true
        // An unknown level (-1) must not pause the app.
        return levelPercent in 0..settings.batteryGuardPercent
    }
}
