package dev.lobha.remapper.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.PowerManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import dev.lobha.remapper.AppFormatters
import dev.lobha.remapper.service.ForegroundPackage
import dev.lobha.remapper.service.GlyphPanelKind
import dev.lobha.remapper.service.glyphPanelKind
import java.util.Locale

internal const val ESSENTIAL_SPACE = "com.nothing.ntessentialspace"
internal const val ESSENTIAL_RECORDER = "com.nothing.ntessentialrecorder"
internal const val GRANT_COMMAND =
    "adb shell pm grant dev.lobha.remapper android.permission.WRITE_SECURE_SETTINGS"

/** The two disable-user lines that free the single press; display and copy share one string. */
internal fun disableUserCommands(): String =
    "adb shell pm disable-user --user 0 $ESSENTIAL_SPACE\n" +
        "adb shell pm disable-user --user 0 $ESSENTIAL_RECORDER"

data class AppEntry(val label: String, val pkg: String)

/** One handler package's state: running, disabled by the user, or not installed at all. */
enum class PackageState { ENABLED, DISABLED, NOT_INSTALLED }

data class PackageStates(val space: PackageState, val recorder: PackageState)

internal fun hasDndAccess(context: Context): Boolean =
    context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

internal fun canWriteSecureSettings(context: Context): Boolean =
    ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.WRITE_SECURE_SETTINGS,
    ) == PackageManager.PERMISSION_GRANTED

internal fun packageStates(context: Context) = PackageStates(
    space = packageStateOf(context, ESSENTIAL_SPACE),
    recorder = packageStateOf(context, ESSENTIAL_RECORDER),
)

/** Tri-state package lookup: enabled, installed-but-disabled, or not installed. */
internal fun packageStateOf(context: Context, pkg: String): PackageState = try {
    if (context.packageManager.getApplicationInfo(pkg, 0).enabled) {
        PackageState.ENABLED
    } else {
        PackageState.DISABLED
    }
} catch (_: PackageManager.NameNotFoundException) {
    PackageState.NOT_INSTALLED
}

internal fun openAppInfo(context: Context, pkg: String) {
    runCatching {
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$pkg"),
            ),
        )
    }
}

/** Where to send the user to grant each capability this module reads. */
internal fun openAccessibilitySettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
}

internal fun openNotificationPolicySettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    }
}

internal fun openUsageAccessSettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }
}

internal fun loadApps(context: Context): List<AppEntry> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = context.packageManager
        .queryIntentActivities(intent, 0)
        .mapNotNull { info ->
            val activity = info.activityInfo ?: return@mapNotNull null
            AppEntry(
                label = info.loadLabel(context.packageManager).toString(),
                pkg = activity.packageName,
            )
        }
    return dedupeAndSortApps(resolved)
}

/**
 * Dedupe by package (first label wins) and sort with the locale's
 * collator (accents/case fold per locale rules, not codepoint order).
 * Pure, so it is tested. Package name breaks label ties stably.
 */
internal fun dedupeAndSortApps(
    apps: List<AppEntry>,
    locale: Locale = Locale.getDefault(),
): List<AppEntry> {
    val byLabel = AppFormatters.labelComparator(locale)
    return apps.distinctBy { it.pkg }
        .sortedWith { a, b ->
            val byLabelOrder = byLabel.compare(a.label, b.label)
            if (byLabelOrder != 0) byLabelOrder else a.pkg.compareTo(b.pkg)
        }
}

/**
 * One snapshot of the cheap capability/device facts the screen reads,
 * including the device-class verdicts sections gate on: which rear
 * Glyph panel (if any) this device has, whether the Essential Space
 * handlers exist at all, and whether a gyroscope is present (twist
 * needs one). Defaults keep test literals compiling; the probe fills
 * the real values on device.
 */
data class AndroidCapabilities(
    val dndAccess: Boolean,
    val canWriteSettings: Boolean,
    val usageAccess: Boolean,
    val packages: PackageStates,
    val panelKind: GlyphPanelKind = GlyphPanelKind.NONE,
    val hasGyroscope: Boolean = true,
    /** True when battery optimization cannot kill us (Unrestricted). Default true = don't nag. */
    val ignoringBatteryOptimizations: Boolean = true,
) {
    /** True when any rear Glyph panel (matrix or segments) can flash on this device. */
    val rearPanelPresent: Boolean get() = panelKind != GlyphPanelKind.NONE

    /** True when either Essential Space handler package exists on this device. */
    val essentialSpacePresent: Boolean
        get() = packages.space != PackageState.NOT_INSTALLED ||
            packages.recorder != PackageState.NOT_INSTALLED
}

/**
 * The capability probe seam: all Context/PackageManager reads the screen
 * needs, in one place with one refresh policy (read at startup and on every
 * ON_RESUME). Sections only ever see the snapshot.
 */
internal object AndroidCapabilitiesProbe {

    fun read(context: Context): AndroidCapabilities = AndroidCapabilities(
        dndAccess = hasDndAccess(context),
        canWriteSettings = canWriteSecureSettings(context),
        usageAccess = ForegroundPackage.hasUsageAccess(context),
        packages = packageStates(context),
        panelKind = glyphPanelKind(),
        hasGyroscope = context.getSystemService(SensorManager::class.java)
            ?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null,
        ignoringBatteryOptimizations = context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) ?: true,
    )
}
