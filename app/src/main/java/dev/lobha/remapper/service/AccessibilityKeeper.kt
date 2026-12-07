package dev.lobha.remapper.service

import android.content.Context
import android.provider.Settings
import dev.lobha.remapper.Config

/**
 * Restores the key service after an update or reboot for users who granted
 * WRITE_SECURE_SETTINGS over ADB. Some builds drop enabled accessibility
 * services on app updates; without this the Essential Key silently stops.
 */
object AccessibilityKeeper {

    const val SERVICE =
        "dev.lobha.remapper/dev.lobha.remapper.service.KeyAccessibilityService"

    /**
     * Adds [service] to a colon-separated enabled-services list exactly once,
     * dropping empty entries. Pure, so it is tested on the JVM.
     */
    fun enabledServicesWith(existing: String?, service: String): String {
        val current = existing.orEmpty().split(':').filter { it.isNotBlank() }
        if (service in current) return current.joinToString(":")
        return (current + service).joinToString(":")
    }

    /** Re-enables the service if the user opted in and the permission is granted. */
    fun restore(context: Context): Boolean {
        if (!Config(context).keepAccessibility) return false
        if (KeyAccessibilityService.isEnabled(context)) return false
        val resolver = context.contentResolver
        val current = Settings.Secure.getString(
            resolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
        return try {
            Settings.Secure.putString(
                resolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                enabledServicesWith(current, SERVICE),
            )
            Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
