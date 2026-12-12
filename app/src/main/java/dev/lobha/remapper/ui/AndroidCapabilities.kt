package dev.lobha.remapper.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ripple
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.lobha.remapper.ActionParams
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Config
import dev.lobha.remapper.Events
import dev.lobha.remapper.TriggerEvent
import dev.lobha.remapper.TriggerIdentity
import dev.lobha.remapper.Picker
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.service.AccessibilityKeeper
import dev.lobha.remapper.service.BatteryPolicy
import dev.lobha.remapper.service.ForegroundPackage
import dev.lobha.remapper.service.KeyAccessibilityService
import dev.lobha.remapper.service.PaymentAppDetector
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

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

internal fun isEnabled(context: Context, pkg: String): Boolean =
    packageStateOf(context, pkg) == PackageState.ENABLED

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

/** Dedupe by package (first label wins) and sort case-insensitively. Pure, so it is tested. */
internal fun dedupeAndSortApps(apps: List<AppEntry>): List<AppEntry> =
    apps.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }

/** One snapshot of the cheap capability booleans the screen reads. */
data class AndroidCapabilities(
    val dndAccess: Boolean,
    val canWriteSettings: Boolean,
    val usageAccess: Boolean,
    val packages: PackageStates,
)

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
    )
}
