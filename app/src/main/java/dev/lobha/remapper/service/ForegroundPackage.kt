package dev.lobha.remapper.service

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process

/**
 * "Which app is in front right now" from usage stats. Needs the Usage-access
 * permission the user grants in Settings; without it every answer is null,
 * which callers treat as "unknown", never as "safe to resume".
 */
object ForegroundPackage {

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        ) == AppOpsManager.MODE_ALLOWED
    }

    /** Package of the most recently resumed activity in the last two minutes. */
    fun current(context: Context): String? {
        if (!hasUsageAccess(context)) return null
        return lastResumedSince(context, System.currentTimeMillis() - 120_000)
    }

    /**
     * Package of the most recently resumed activity at or after [sinceMs], or
     * null when nothing resumed since then. Used for payment auto-resume so
     * only activity changes *after* the pause can end it.
     */
    fun currentSince(context: Context, sinceMs: Long): String? {
        if (!hasUsageAccess(context)) return null
        return lastResumedSince(context, sinceMs)
    }

    private fun lastResumedSince(context: Context, sinceMs: Long): String? {
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE)
            as? UsageStatsManager ?: return null
        val events = manager.queryEvents(sinceMs, System.currentTimeMillis()) ?: return null
        val event = UsageEvents.Event()
        var foreground: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                foreground = event.packageName
            }
        }
        return foreground
    }
}
