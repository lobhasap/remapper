package dev.lobha.remapper.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.Config
import dev.lobha.remapper.KeyInfo
import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.service.AccessibilityKeeper
import dev.lobha.remapper.service.BatteryPolicy
import dev.lobha.remapper.service.PaymentAppDetector
import kotlin.math.roundToInt

/**
 * Everything a numbered section needs, handed in from the screen root: the
 * settings snapshot, the capability snapshot, live flows' current values and
 * the callbacks that belong to the root (picker hosting, capability refresh).
 * Sections own their rows and local decisions behind this seam; the root
 * only composes them in order.
 */
internal class SectionEnv(
    val context: Context,
    val state: RemapperState,
    val settings: Settings,
    val actions: Map<Trigger, ActionSpec>,
    val capabilities: AndroidCapabilities,
    val accessibilityOn: Boolean,
    val gesturesRunning: Boolean,
    val gesturesPaused: Boolean,
    val scanCode: Int,
    val learning: Boolean,
    val lastKey: KeyInfo?,
    val lastTrigger: String,
    val autoAddMessage: String?,
    val clipboard: ClipboardManager,
    val onTriggerClick: (Trigger) -> Unit,
    val onWatchPickerOpen: () -> Unit,
    val onAutoAddMessage: (String?) -> Unit,
    val onPaymentsActionHandled: () -> Unit,
)

@Composable
internal fun EssentialKeySection(env: SectionEnv) {
    val settings = env.settings
    val state = env.state
    SectionCard(
        index = "01",
        title = "Essential Key",
        meta = "SCAN ${env.scanCode}",
        subtitle = "scanCode ${env.scanCode} · " +
            if (settings.consumeKey) "app owns the press" else "Nothing OS also sees it",
    ) {
        ServiceRow(
            title = "Accessibility service",
            subtitle = if (env.accessibilityOn) "Intercepting the key" else "Tap to enable in Settings",
            value = if (env.accessibilityOn) "ON" else "OFF",
            valueColor = if (env.accessibilityOn) goodColor() else MaterialTheme.colorScheme.primary,
            onClick = {
                env.context.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
            },
        )
        Divider()
        SwitchRow(
            title = "Capture the press",
            subtitle = "Stop Nothing OS handling the key too",
            checked = settings.consumeKey,
        ) {
            state.setConsumeKey(it)
        }
        Divider()
        SwitchRow(
            title = "Camera shutter",
            subtitle = "While a camera is open, the key takes the photo",
            checked = settings.cameraShutter,
        ) {
            state.setCameraShutter(it)
        }
        Divider()
        SwitchRow(
            title = "Keep enabled after updates",
            subtitle = if (env.capabilities.canWriteSettings) {
                "Restores the key service after an update or reboot"
            } else {
                "Needs a one-time ADB grant"
            },
            checked = settings.keepAccessibility,
        ) { state.setKeepAccessibility(it) }
        AnimatedVisibility(
            visible = settings.keepAccessibility && !env.capabilities.canWriteSettings,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                Spacer(Modifier.height(8.dp))
                Text(
                    GRANT_COMMAND,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 16.sp,
                    color = InkDim,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                        .padding(12.dp),
                )
                TextButton(onClick = {
                    env.clipboard.setText(AnnotatedString(GRANT_COMMAND))
                }) {
                    Text("Copy command", fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Trigger.keyTriggers().forEach { trigger ->
            TriggerCard(
                trigger = trigger,
                action = env.actions[trigger] ?: ActionSpec(),
                onClick = { env.onTriggerClick(trigger) },
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun MotionGesturesSection(env: SectionEnv) {
    val settings = env.settings
    val state = env.state
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    SectionCard(
        index = "02",
        title = "Motion gestures",
        meta = when {
            env.gesturesPaused -> "PAUSED"
            env.gesturesRunning -> "LISTENING"
            settings.gesturesEnabled -> "STARTING"
            else -> "OFF"
        },
        subtitle = "Moto-style, straight from the sensors",
    ) {
        SwitchRow(
            title = "Gesture listener",
            subtitle = when {
                env.gesturesPaused -> "Paused to save battery"
                env.gesturesRunning -> "Listening for chop, twist and flip"
                settings.gesturesEnabled -> "Starting…"
                else -> "Off"
            },
            checked = settings.gesturesEnabled,
        ) { checked ->
            if (checked &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    env.context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            state.setGesturesEnabled(checked)
        }

        Spacer(Modifier.height(8.dp))
        Divider()
        SettingSlider(
            label = "Chop sensitivity",
            value = settings.chopSensitivity,
            valueText = "${(settings.chopSensitivity * 100).toInt()}%",
            range = Config.SENSITIVITY_MIN..Config.SENSITIVITY_MAX,
            onChange = state::setChopSensitivity,
        )
        SettingSlider(
            label = "Twist sensitivity",
            value = settings.twistSensitivity,
            valueText = "${(settings.twistSensitivity * 100).toInt()}%",
            range = Config.SENSITIVITY_MIN..Config.SENSITIVITY_MAX,
            onChange = state::setTwistSensitivity,
        )
        Text(
            "Lower a slider if chop and twist get confused.",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(8.dp))
        Trigger.motionTriggers().forEach { trigger ->
            TriggerCard(
                trigger = trigger,
                action = env.actions[trigger] ?: ActionSpec(),
                onClick = { env.onTriggerClick(trigger) },
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun FeelSection(env: SectionEnv) {
    val settings = env.settings
    val state = env.state
    SectionCard(index = "03", title = "Feel", subtitle = null) {
        Text("Haptic tick", fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(
            "A short buzz when a trigger fires",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(100))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(100))
                .padding(4.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf("Off" to 0, "Light" to 1, "Medium" to 2, "Strong" to 3)
                .forEach { (label, value) ->
                    val selected = settings.hapticStrength == value
                    val segmentColor by animateColorAsState(
                        if (selected) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            Color.Transparent
                        },
                        tween(180),
                        label = "hapticSegment",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(100))
                            .background(segmentColor)
                            .selectable(
                                selected = selected,
                                onClick = { state.setHapticStrength(value) },
                                role = Role.RadioButton,
                            )
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.background
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
        }
        Divider()
        ServiceRow(
            title = "Silent mode access",
            subtitle = if (env.capabilities.dndAccess) {
                "Ring cycle can reach silent"
            } else {
                "Tap to allow ring cycle to reach silent"
            },
            value = if (env.capabilities.dndAccess) "ON" else "OFF",
            valueColor = if (env.capabilities.dndAccess) goodColor() else MaterialTheme.colorScheme.primary,
            onClick = {
                env.context.startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            },
        )
    }
}

@Composable
internal fun WhenLockedSection(env: SectionEnv) {
    val settings = env.settings
    val state = env.state
    SectionCard(
        index = "04",
        title = "When locked",
        subtitle = "Lock screen and pocket guards",
    ) {
        SwitchRow(
            title = "Ignore key",
            subtitle = "Blocks pocket presses on the lock screen",
            checked = settings.onlyWhenUnlocked,
        ) { state.setOnlyWhenUnlocked(it) }
        Divider()
        SwitchRow(
            title = "Ignore gestures",
            subtitle = "Chop, twist and flip only act when unlocked",
            checked = settings.ignoreGesturesWhenLocked,
        ) { state.setIgnoreGesturesWhenLocked(it) }
        Divider()
        SwitchRow(
            title = "Ignore camera launch",
            subtitle = "The Open camera action does nothing when locked",
            checked = settings.ignoreCameraWhenLocked,
        ) { state.setIgnoreCameraWhenLocked(it) }
    }
}

@Composable
internal fun BatterySection(env: SectionEnv) {
    val settings = env.settings
    val state = env.state
    SectionCard(
        index = "05",
        title = "Battery",
        meta = if (settings.batteryGuard) "${settings.batteryGuardPercent}%" else "OFF",
        subtitle = "Pause the remapper to save power",
    ) {
        SwitchRow(
            title = "Pause on low battery",
            subtitle = "Key and gestures stop below the limit",
            checked = settings.batteryGuard,
        ) { state.setBatteryGuard(it) }
        AnimatedVisibility(
            visible = settings.batteryGuard,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                Divider()
                SettingSlider(
                    label = "Pause below",
                    value = settings.batteryGuardPercent.toFloat(),
                    valueText = "${settings.batteryGuardPercent}%",
                    range = BatteryPolicy.MIN_PERCENT.toFloat()..BatteryPolicy.MAX_PERCENT.toFloat(),
                    onChange = { state.setBatteryGuardPercent(it.roundToInt()) },
                )
                Divider()
                SwitchRow(
                    title = "Pause in battery saver",
                    subtitle = "Also stop while Android Battery Saver is on",
                    checked = settings.batteryGuardSaver,
                ) { state.setBatteryGuardSaver(it) }
            }
        }
    }
}

@Composable
internal fun PaymentsSection(env: SectionEnv) {
    val settings = env.settings
    val state = env.state
    SectionCard(
        index = "06",
        title = "Payments",
        meta = if (settings.paymentGuard) "ARMED" else "OFF",
        subtitle = "Banking apps block accessibility",
    ) {
        SwitchRow(
            title = "Auto-pause for payment apps",
            subtitle = if (settings.paymentGuard) {
                "Key turns itself off while a chosen app is open"
            } else {
                "UPI apps refuse payments while accessibility is on"
            },
            checked = settings.paymentGuard,
        ) { state.setPaymentGuard(it) }
        AnimatedVisibility(
            visible = settings.paymentGuard && !env.capabilities.canWriteSettings,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Auto-pause needs the one-time ADB grant:",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    GRANT_COMMAND,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 16.sp,
                    color = InkDim,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                        .padding(12.dp),
                )
                TextButton(onClick = {
                    env.clipboard.setText(AnnotatedString(GRANT_COMMAND))
                }) {
                    Text("Copy command", fontSize = 12.sp)
                }
            }
        }
        AnimatedVisibility(
            visible = settings.paymentGuard,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                Divider()
                ServiceRow(
                    title = "Auto-resume when you leave",
                    subtitle = if (env.capabilities.usageAccess) {
                        "Gesture listener brings the key back afterwards"
                    } else {
                        "Tap to allow, so the key returns by itself"
                    },
                    value = if (env.capabilities.usageAccess) "ON" else "OFF",
                    valueColor = if (env.capabilities.usageAccess) goodColor() else MaterialTheme.colorScheme.primary,
                    onClick = {
                        env.context.startActivity(Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS))
                    },
                )
                Divider()
                Text(
                    "Apps that pause the key",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(4.dp))
                settings.paymentGuardApps.sorted().forEach { pkg ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                env.capabilities.apps.firstOrNull { it.pkg == pkg }?.label ?: pkg,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                pkg,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { state.removeWatchPackage(pkg) }) {
                            Text("Remove", fontSize = 12.sp)
                        }
                    }
                }
                if (settings.paymentGuardApps.isEmpty()) {
                    Text(
                        "None yet — add your payment or banking app.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                OutlineAction("Add an app") { env.onWatchPickerOpen() }
                Spacer(Modifier.height(8.dp))
                OutlineAction("Auto-add payment apps") {
                    val found = PaymentAppDetector.detect(env.context)
                    val added = found - settings.paymentGuardApps
                    state.addWatchPackages(found)
                    env.onAutoAddMessage(
                        when {
                            found.isEmpty() -> "No payment apps found on this phone"
                            added.isEmpty() ->
                                "All ${found.size} payment app(s) already in the list"

                            else -> "Added ${added.size} payment app(s) from this phone"
                        },
                    )
                }
                env.autoAddMessage?.let { message ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        message,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Divider()
        ServiceRow(
            title = if (env.accessibilityOn) "Pause key for payments" else "Resume key",
            subtitle = if (env.accessibilityOn) {
                "Off until you resume — use before opening a UPI app"
            } else {
                "Put the Essential Key service back on"
            },
            value = if (env.accessibilityOn) "ON" else "OFF",
            valueColor = if (env.accessibilityOn) goodColor() else MaterialTheme.colorScheme.primary,
            onClick = {
                val handled = if (env.accessibilityOn) {
                    AccessibilityKeeper.pause(env.context)
                } else {
                    AccessibilityKeeper.resume(env.context)
                }
                if (!handled) {
                    env.context.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                env.onPaymentsActionHandled()
            },
        )
        Text(
            "Or add the \"Remapper key\" tile in Quick Settings for the same toggle.",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun KeyTestSection(env: SectionEnv) {
    val key = env.lastKey
    SectionCard(
        index = "07",
        title = "Key test",
        subtitle = "Live hardware events — nothing is fired",
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black)
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                .padding(16.dp),
        ) {
            Text(
                text = if (key == null) {
                    "Press the Essential Key…"
                } else {
                    "scan ${key.scanCode}  code ${key.keyCode}\n" +
                        "device ${key.deviceId}  ${if (key.action == 0) "DOWN" else "UP"}"
                },
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 19.sp,
                color = Ink,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "LAST ACTION · ${env.lastTrigger.ifBlank { "none" }}".uppercase(),
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                letterSpacing = 1.sp,
                color = if (env.lastTrigger.isBlank()) {
                    InkDim
                } else {
                    NothingRed
                },
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlineAction(if (env.learning) "Listening… press the key" else "Learn this key") {
            env.state.startLearning()
        }
    }
}

@Composable
internal fun FreeSinglePressSection(env: SectionEnv) {
    SectionCard(
        index = "08",
        title = "Free the single press",
        subtitle = "Optional · double, triple and long already work",
    ) {
        Text(
            "Nothing OS keeps the single press for Essential Space. " +
                "Turn on \"Activate with single tap before use\" in Settings, " +
                "or disable the handlers below.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        PackageRow("Essential Space", ESSENTIAL_SPACE, env.capabilities.packages.space)
        PackageRow("Essential Recorder", ESSENTIAL_RECORDER, env.capabilities.packages.recorder)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineAction("Space info") { openAppInfo(env.context, ESSENTIAL_SPACE) }
            OutlineAction("Recorder info") { openAppInfo(env.context, ESSENTIAL_RECORDER) }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "adb shell pm disable-user --user 0 $ESSENTIAL_SPACE\n" +
                "adb shell pm disable-user --user 0 $ESSENTIAL_RECORDER",
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            lineHeight = 16.sp,
            color = InkDim,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
                .padding(12.dp),
        )
        TextButton(onClick = {
            env.clipboard.setText(
                AnnotatedString(
                    "adb shell pm disable-user --user 0 $ESSENTIAL_SPACE\n" +
                        "adb shell pm disable-user --user 0 $ESSENTIAL_RECORDER",
                ),
            )
        }) {
            Text("Copy commands", fontSize = 12.sp)
        }
    }
}

@Composable
internal fun ResetSection(env: SectionEnv) {
    SectionCard(index = "09", title = "Reset", subtitle = null) {
        ServiceRow(
            title = "Restore defaults",
            subtitle = "Every trigger back to stock",
            value = "RESET",
            valueColor = MaterialTheme.colorScheme.primary,
            onClick = env.state::resetActions,
        )
    }
}
