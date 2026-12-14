package dev.lobha.remapper.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat as AndroidDateFormat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lobha.remapper.service.AppRuntime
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.lobha.remapper.ActionParams
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.AppFormatters
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Config
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.Picker
import dev.lobha.remapper.RearTextStyle
import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.service.BatteryPolicy
import dev.lobha.remapper.service.GestureStatus
import kotlin.math.roundToInt
import java.util.Locale
import java.util.UUID

@Composable
internal fun EssentialKeySection(
    accessibilityOn: Boolean,
    settings: Settings,
    setConsumeKey: (Boolean) -> Unit,
    setCameraShutter: (Boolean) -> Unit,
    setKeepAccessibility: (Boolean) -> Unit,
    scanCode: Int,
    canWriteSettings: Boolean,
    actions: Map<Trigger, ActionSpec>,
    onTriggerClick: (Trigger) -> Unit,
) {
    val context = LocalContext.current

    SectionCard(
        index = "01",
        title = "Essential Key",
        meta = if (scanCode > 0) "SCAN ${scanCode}" else "NOT LEARNED",
        subtitle = if (scanCode > 0) {
            "scanCode ${scanCode} · " +
                if (settings.consumeKey) "app owns the press" else "Nothing OS also sees it"
        } else {
            "No key learned yet — use Learn this key in Key test"
        },
    ) {
        ServiceRow(
            title = "Accessibility service",
            subtitle = if (accessibilityOn) "Intercepting the key" else "Tap to enable in Settings",
            value = if (accessibilityOn) "ON" else "OFF",
            valueColor = if (accessibilityOn) goodColor() else MaterialTheme.colorScheme.primary,
            onClick = {
                openAccessibilitySettings(context)
            },
        )
        Divider()
        SwitchRow(
            title = "Capture the press",
            subtitle = "Stop Nothing OS handling the key too",
            checked = settings.consumeKey,
        ) {
            setConsumeKey(it)
        }
        Divider()
        SwitchRow(
            title = "Camera shutter",
            subtitle = "While a camera is open, the key takes the photo",
            checked = settings.cameraShutter,
        ) {
            setCameraShutter(it)
        }
        Divider()
        SwitchRow(
            title = "Keep enabled after updates",
            subtitle = if (canWriteSettings) {
                "Restores the key service after an update or reboot"
            } else {
                "Needs a one-time ADB grant"
            },
            checked = settings.keepAccessibility,
        ) { setKeepAccessibility(it) }
        AnimatedVisibility(
            visible = settings.keepAccessibility && !canWriteSettings,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                Spacer(Modifier.height(8.dp))
                CommandBlock(GRANT_COMMAND)
            }
        }

        Spacer(Modifier.height(8.dp))
        TriggerCardList(Trigger.keyTriggers(), actions, onTriggerClick)
    }
}

/** Request the runtime notification permission only when turning gestures on needs it. */
internal fun shouldRequestNotificationPermission(
    sdkInt: Int,
    granted: Boolean,
    turningOn: Boolean,
): Boolean = turningOn && sdkInt >= Build.VERSION_CODES.TIRAMISU && !granted

@Composable
internal fun MotionGesturesSection(
    gestureStatus: GestureStatus,
    settings: Settings,
    setGesturesEnabled: (Boolean) -> Unit,
    setChopSensitivity: (Float) -> Unit,
    setTwistSensitivity: (Float) -> Unit,
    actions: Map<Trigger, ActionSpec>,
    onTriggerClick: (Trigger) -> Unit,
    onPracticeClick: () -> Unit,
    onSliderFinished: () -> Unit,
    hasGyroscope: Boolean = true,
    showBatteryGuidance: Boolean = false,
    onBatteryGuidanceClick: () -> Unit = {},
) {
    val context = LocalContext.current

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    SectionCard(
        index = "02",
        title = "Motion gestures",
        meta = gestureStatus.name,
        subtitle = "Moto-style, straight from the sensors",
    ) {
        SwitchRow(
            title = "Gesture listener",
            subtitle = gestureStatusSubtitle(gestureStatus),
            checked = settings.gesturesEnabled,
        ) { checked ->
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (shouldRequestNotificationPermission(Build.VERSION.SDK_INT, granted, checked)) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            setGesturesEnabled(checked)
        }

        if (showBatteryGuidance) {
            Spacer(Modifier.height(8.dp))
            ServiceRow(
                title = "Keep gestures alive",
                subtitle = "Battery optimization can kill the listener — allow unrestricted battery use",
                value = "OPEN",
                valueColor = MaterialTheme.colorScheme.primary,
                onClick = onBatteryGuidanceClick,
            )
        }

        Spacer(Modifier.height(8.dp))
        Divider()
        SettingSlider(
            label = "Chop sensitivity",
            value = settings.chopSensitivity,
            valueText = sensitivityPercentText(settings.chopSensitivity),
            readoutValue = (settings.chopSensitivity * 100).toInt(),
            range = Config.SENSITIVITY_MIN..Config.SENSITIVITY_MAX,
            onChange = setChopSensitivity,
            onChangeFinished = onSliderFinished,
        )
        SettingSlider(
            label = "Twist sensitivity",
            value = settings.twistSensitivity,
            valueText = sensitivityPercentText(settings.twistSensitivity),
            readoutValue = (settings.twistSensitivity * 100).toInt(),
            range = Config.SENSITIVITY_MIN..Config.SENSITIVITY_MAX,
            onChange = setTwistSensitivity,
            onChangeFinished = onSliderFinished,
        )
        Text(
            "Lower a slider if chop and twist get confused.",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!hasGyroscope) {
            Text(
                "Twist needs a gyroscope — this phone doesn't have one, so twist can't fire.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(8.dp))
        TriggerCardList(Trigger.motionTriggers(), actions, onTriggerClick)

        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onPracticeClick,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text("Practice gestures", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Subtitle for the gesture-listener switch, by live gesture status. */
internal fun gestureStatusSubtitle(status: GestureStatus): String = when (status) {
    GestureStatus.PAUSED -> "Paused to save battery"
    GestureStatus.LISTENING -> "Listening for chop, twist and flip"
    GestureStatus.STARTING -> "Starting..."
    GestureStatus.OFF -> "Off"
}

/** Sensitivity slider value text (range 0.5..2.0 renders "50%".."200%"). */
internal fun sensitivityPercentText(value: Float): String = "${(value * 100).toInt()}%"

/** Display label for a watched package: its installed label, else the package name itself. */
internal fun appLabelOrFallback(apps: List<AppEntry>, pkg: String): String =
    apps.firstOrNull { it.pkg == pkg }?.label ?: pkg

/**
 * Rear-schedule switch subtitle derived from the snapshot window.
 * Times go through the user-clock formatter (device locale +
 * 12/24-hour preference); the defaults keep the 24-hour form.
 */
internal fun rearScheduleSubtitle(
    enabled: Boolean,
    startMinutes: Int,
    endMinutes: Int,
    locale: Locale = Locale.getDefault(),
    use24Hour: Boolean = true,
): String =
    if (enabled) {
        "Only flashes ${AppFormatters.minutesOfDay(startMinutes, locale, use24Hour)} – " +
            AppFormatters.minutesOfDay(endMinutes, locale, use24Hour)
    } else {
        "Flash rear animations only during a daily window"
    }

/**
 * The time-of-day choice dialog shared by the rear-schedule start and
 * end rows (was two near-identical AlertDialog blocks).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeChoiceDialog(
    title: String,
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onSet: (Int) -> Unit,
) {
    val context = LocalContext.current
    val pickerState = rememberTimePickerState(
        initialHour = initialMinutes / 60,
        initialMinute = initialMinutes % 60,
        is24Hour = AndroidDateFormat.is24HourFormat(context),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = pickerState) },
        confirmButton = {
            TextButton(
                onClick = { onSet(pickerState.hour * 60 + pickerState.minute) },
            ) { Text("Set") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeelSection(
    settings: Settings,
    setHapticStrength: (Int) -> Unit,
    dndAccess: Boolean,
    setRearMatrixDisplay: (Boolean) -> Unit,
    setRearScheduleEnabled: (Boolean) -> Unit,
    setRearStartMinutes: (Int) -> Unit,
    setRearEndMinutes: (Int) -> Unit,
    onPreviewRear: () -> Unit,
    rearPanelPresent: Boolean,
) {
    val context = LocalContext.current
    val locale = Locale.getDefault()
    val use24Hour = AndroidDateFormat.is24HourFormat(context)
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }

    SectionCard(index = "03", title = "Feel", subtitle = null) {
        if (rearPanelPresent) {
            SwitchRow(
                title = "Rear matrix",
                subtitle = "Flash the action pattern on the back Glyph Matrix panel",
                checked = settings.rearMatrixDisplay,
            ) { setRearMatrixDisplay(it) }
            Divider()
            SwitchRow(
                title = "Rear schedule",
                subtitle = rearScheduleSubtitle(
                    settings.rearScheduleEnabled,
                    settings.rearStartMinutes,
                    settings.rearEndMinutes,
                    locale = locale,
                    use24Hour = use24Hour,
                ),
                checked = settings.rearScheduleEnabled,
            ) { setRearScheduleEnabled(it) }
            Divider()
            ServiceRow(
                title = "Rear starts",
                subtitle = "Rear flashes begin",
                value = AppFormatters.minutesOfDay(settings.rearStartMinutes, locale, use24Hour),
                valueColor = MaterialTheme.colorScheme.primary,
                onClick = { showStartPicker = true },
            )
            Divider()
            ServiceRow(
                title = "Rear ends",
                subtitle = "Rear flashes stop (earlier than start = overnight)",
                value = AppFormatters.minutesOfDay(settings.rearEndMinutes, locale, use24Hour),
                valueColor = MaterialTheme.colorScheme.primary,
                onClick = { showEndPicker = true },
            )
            Divider()
            ServiceRow(
                title = "Preview rear matrix",
                subtitle = "Flash the double-press pattern on the back panel",
                value = "SHOW",
                valueColor = MaterialTheme.colorScheme.primary,
                onClick = onPreviewRear,
            )
            Divider()
        }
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
                                onClick = { setHapticStrength(value) },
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
            subtitle = if (dndAccess) {
                "Ring cycle can reach silent"
            } else {
                "Tap to allow ring cycle to reach silent"
            },
            value = if (dndAccess) "ON" else "OFF",
            valueColor = if (dndAccess) goodColor() else MaterialTheme.colorScheme.primary,
            onClick = {
                openNotificationPolicySettings(context)
            },
        )

        if (showStartPicker) {
            TimeChoiceDialog(
                title = "Rear flashes start",
                initialMinutes = settings.rearStartMinutes,
                onDismiss = { showStartPicker = false },
                onSet = { setRearStartMinutes(it); showStartPicker = false },
            )
        }

        if (showEndPicker) {
            TimeChoiceDialog(
                title = "Rear flashes end",
                initialMinutes = settings.rearEndMinutes,
                onDismiss = { showEndPicker = false },
                onSet = { setRearEndMinutes(it); showEndPicker = false },
            )
        }
    }
}

@Composable
internal fun WhenLockedSection(
    settings: Settings,
    setOnlyWhenUnlocked: (Boolean) -> Unit,
    setIgnoreGesturesWhenLocked: (Boolean) -> Unit,
    setIgnoreCameraWhenLocked: (Boolean) -> Unit,
) {

    SectionCard(
        index = "04",
        title = "When locked",
        subtitle = "Lock screen and pocket guards",
    ) {
        SwitchRow(
            title = "Ignore key",
            subtitle = "Blocks pocket presses on the lock screen",
            checked = settings.onlyWhenUnlocked,
        ) { setOnlyWhenUnlocked(it) }
        Divider()
        SwitchRow(
            title = "Ignore gestures",
            subtitle = "Chop, twist and flip only act when unlocked",
            checked = settings.ignoreGesturesWhenLocked,
        ) { setIgnoreGesturesWhenLocked(it) }
        Divider()
        SwitchRow(
            title = "Ignore camera launch",
            subtitle = "The Open camera action does nothing when locked",
            checked = settings.ignoreCameraWhenLocked,
        ) { setIgnoreCameraWhenLocked(it) }
    }
}

@Composable
internal fun BatterySection(
    settings: Settings,
    setBatteryGuard: (Boolean) -> Unit,
    setBatteryGuardPercent: (Int) -> Unit,
    setBatteryGuardSaver: (Boolean) -> Unit,
    onSliderFinished: () -> Unit,
) {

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
        ) { setBatteryGuard(it) }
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
                    readoutValue = settings.batteryGuardPercent,
                    range = BatteryPolicy.MIN_PERCENT.toFloat()..BatteryPolicy.MAX_PERCENT.toFloat(),
                    onChange = { setBatteryGuardPercent(it.roundToInt()) },
                    onChangeFinished = onSliderFinished,
                )
                Divider()
                SwitchRow(
                    title = "Pause in battery saver",
                    subtitle = "Also stop while Android Battery Saver is on",
                    checked = settings.batteryGuardSaver,
                ) { setBatteryGuardSaver(it) }
            }
        }
    }
}

@Composable
internal fun PaymentsSection(
    settings: Settings,
    setPaymentGuard: (Boolean) -> Unit,
    onAutoAddDetected: () -> String,
    removeWatchPackage: (String) -> Unit,
    canWriteSettings: Boolean,
    usageAccess: Boolean,
    apps: List<AppEntry>,
    accessibilityOn: Boolean,
    onWatchPickerOpen: () -> Unit,
    onTogglePayments: () -> Boolean,
) {
    val context = LocalContext.current
    var autoAddMessage by remember { mutableStateOf<String?>(null) }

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
        ) { setPaymentGuard(it) }
        AnimatedVisibility(
            visible = settings.paymentGuard && !canWriteSettings,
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
                CommandBlock(GRANT_COMMAND)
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
                    subtitle = if (usageAccess) {
                        "Payment watchdog brings the key back afterwards"
                    } else {
                        "Tap to allow, so the key returns by itself"
                    },
                    value = if (usageAccess) "ON" else "OFF",
                    valueColor = if (usageAccess) goodColor() else MaterialTheme.colorScheme.primary,
                    onClick = {
                        openUsageAccessSettings(context)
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
                                appLabelOrFallback(apps, pkg),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                pkg,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { removeWatchPackage(pkg) }) {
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
            }
        }
        Divider()
        ServiceRow(
            title = if (accessibilityOn) "Pause key for payments" else "Resume key",
            subtitle = if (accessibilityOn) {
                "Off until you resume — use before opening a UPI app"
            } else {
                "Put the Essential Key service back on"
            },
            value = if (accessibilityOn) "ON" else "OFF",
            valueColor = if (accessibilityOn) goodColor() else MaterialTheme.colorScheme.primary,
            onClick = {
                val handled = onTogglePayments()
                if (!handled) {
                    openAccessibilitySettings(context)
                }
            },
        )
        Text(
            "Or add the \"Remapper key\" tile in Quick Settings for the same toggle.",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Divider()
        Spacer(Modifier.height(10.dp))
        OutlineAction("Add an app") { onWatchPickerOpen() }
        Spacer(Modifier.height(8.dp))
        OutlineAction("Auto-add payment apps") {
            autoAddMessage = onAutoAddDetected()
        }
        autoAddMessage?.let { message ->
            Spacer(Modifier.height(6.dp))
            Text(
                message,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun KeyTestSection(
    learning: Boolean,
    onStartLearning: () -> Unit,
    onKeyLearned: () -> Unit,
    learningRemainingMs: () -> Long?,
) {
    // Collected here, not by the screen root, so key events recompose only
    // this section instead of the whole screen.
    val lastKey by AppRuntime.instance.lastKey.collectAsStateWithLifecycle()
    val lastTrigger by AppRuntime.instance.lastTrigger.collectAsStateWithLifecycle()
    val learningNow by rememberUpdatedState(learning)

    // While learning, the service persists the captured key directly; sync
    // live so the panel stops saying "Listening..." without a resume.
    LaunchedEffect(lastKey) {
        val k = lastKey
        if (learningNow && k != null) onKeyLearned()
    }

    // The learning window expires on its own (identity module verdict);
    // wake at expiry and re-sync so the panel drops "Listening..." on
    // time. Each wake re-reads the remaining window, so re-tapping
    // "Learn this key" (re-arming) is picked up by the next iteration.
    LaunchedEffect(learning) {
        while (learningNow) {
            val remaining = learningRemainingMs() ?: break
            delay(remaining + 50)
            onKeyLearned()
        }
    }

    val key = lastKey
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
                    "Press the Essential Key..."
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
                "LAST ACTION: ${lastTrigger.ifBlank { "none" }}".uppercase(),
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                letterSpacing = 1.sp,
                color = if (lastTrigger.isBlank()) {
                    InkDim
                } else {
                    NothingRed
                },
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlineAction(if (learning) "Listening... press the key" else "Learn this key") {
            onStartLearning()
        }
    }
}

@Composable
internal fun FreeSinglePressSection(
    packages: PackageStates,
) {
    val context = LocalContext.current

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
        PackageRow("Essential Space", ESSENTIAL_SPACE, packages.space)
        PackageRow("Essential Recorder", ESSENTIAL_RECORDER, packages.recorder)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineAction("Space info") { openAppInfo(context, ESSENTIAL_SPACE) }
            OutlineAction("Recorder info") { openAppInfo(context, ESSENTIAL_RECORDER) }
        }
        Spacer(Modifier.height(10.dp))
        CommandBlock(disableUserCommands(), copyLabel = "Copy commands")
    }
}

@Composable
internal fun ResetSection(
    onResetActions: () -> Unit,
) {
    var showConfirm by remember { mutableStateOf(false) }

    SectionCard(index = "09", title = "Reset", subtitle = null) {
        ServiceRow(
            title = "Restore defaults",
            subtitle = "Every trigger back to stock",
            value = "RESET",
            valueColor = MaterialTheme.colorScheme.primary,
            onClick = { showConfirm = true },
        )
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("Restore defaults?") },
            text = {
                Text("Every trigger mapping goes back to stock. Your settings and custom sequences are not changed.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirm = false
                        onResetActions()
                    },
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun CustomSequencesSection(
    sequences: List<CustomSequence>,
    apps: List<AppEntry>,
    actions: Map<Trigger, ActionSpec>,
    onSave: (CustomSequence) -> Unit,
    onDelete: (String) -> Unit,
    onAppsPickerOpen: () -> Unit = {},
    rearPanelPresent: Boolean = true,
) {
    var editingId by remember { mutableStateOf<String?>(null) }
    val draft = remember { SequenceDraft() }
    // Sequence-output picker flow (see PickerFlow.kt); commits route to
    // the draft. The app-list reload fires from PickerFlowSheets when
    // its app sheet opens, so newly installed apps show up without a
    // per-resume reload of the whole list.
    val outputFlow = remember { PickerFlow<Unit>() }
    outputFlow.onCommit = { _, spec -> draft.updateAction(spec) }

    fun openNew() {
        editingId = "new"
        draft.openNew()
        outputFlow.dismiss()
    }

    fun openExisting(seq: CustomSequence) {
        editingId = seq.id
        draft.openExisting(seq)
        outputFlow.dismiss()
    }

    SectionCard(
        index = "10",
        title = "Custom sequences",
        subtitle = "Chain key presses and gestures — steps still fire, completing the chain also runs its output",
    ) {
        if (sequences.isEmpty() && editingId == null) {
            Text(
                "No custom sequences yet.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
        }
        sequences.forEach { seq ->
            ServiceRow(
                title = seq.stepsLabel,
                subtitle = seq.action.display +
                    if (seq.rearText.isNotBlank()) " · rear: \"${seq.rearText}\"" else "",
                value = "EDIT",
                valueColor = MaterialTheme.colorScheme.primary,
                onClick = { openExisting(seq) },
            )
            Divider()
        }

        if (editingId == null) {
            Button(onClick = { openNew() }) { Text("New sequence") }
        } else {
            Text("Steps (in order, within 2 seconds each)", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            if (draft.steps.isEmpty()) {
                Text(
                    "No steps yet — tap inputs below to add (2 to 5).",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            draft.steps.forEachIndexed { index, trigger ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${index + 1}. ${trigger.label}", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = { draft.removeStepAt(index) },
                    ) { Text("Remove") }
                }
            }
            val doNothingSteps = draft.doNothingStepLabels(actions)
            if (doNothingSteps.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Note: step ${doNothingSteps.joinToString(", ")} is set to Do nothing — it won't advance this sequence. Map it to an action first.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text("Tap to add a step:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Trigger.entries.forEach { trigger ->
                    FilterChip(
                        selected = false,
                        enabled = draft.canAddStep,
                        onClick = { draft.addStep(trigger) },
                        label = { Text(trigger.label) },
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("Output", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            ServiceRow(
                title = draft.action.display,
                subtitle = "Runs when the chain completes — tap to change",
                value = "SET",
                valueColor = MaterialTheme.colorScheme.primary,
                onClick = {
                    outputFlow.openAction(
                        Unit, "Sequence output", "Runs when the chain completes", draft.action,
                    )
                },
            )
            Spacer(Modifier.height(8.dp))
            if (rearPanelPresent) {
                Text("Rear panel text (optional)", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = draft.rearText,
                    onValueChange = { draft.updateRearText(it) },
                    label = { Text("Text to display") },
                    placeholder = { Text("e.g. HI!") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Shown on the back panel when this sequence fires. Leave empty for the default double-press animation.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Text("Animation style", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RearTextStyle.entries.forEach { style ->
                        FilterChip(
                            selected = draft.rearStyle == style,
                            onClick = { draft.updateRearStyle(style) },
                            label = {
                                Text(
                                    style.name.lowercase().replaceFirstChar { it.uppercase() },
                                )
                            },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (editingId != "new") {
                    TextButton(
                        onClick = {
                            onDelete(editingId ?: return@TextButton)
                            editingId = null
                        },
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { editingId = null }) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(
                    enabled = draft.canSave,
                    onClick = {
                        val id = if (editingId == "new") UUID.randomUUID().toString() else editingId ?: return@Button
                        onSave(draft.toSequence(id))
                        editingId = null
                    },
                ) { Text("Save sequence") }
            }
            if (!draft.canSave) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Add at least 2 steps to save.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    PickerFlowSheets(
        flow = outputFlow,
        apps = apps,
        onAppSheetOpen = onAppsPickerOpen,
    )
}

@Composable
internal fun SupportSection(onSupportClick: () -> Unit) {
    SectionCard(
        index = "11",
        title = "Support Remapper",
        subtitle = "Optional — the app stays free either way",
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.primaryContainer,
                    RoundedCornerShape(16.dp),
                )
                .padding(16.dp),
        ) {
            Column {
                Text(
                    "Hi, I'm an indie developer, and Remapper is a side project built in my free hours — no ads, no tracking, no account. If it makes your Nothing Phone a little better, a small tip helps me keep improving it. Even ₹1 genuinely helps. Thank you for using it.",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onSupportClick,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Support on Razorpay  →", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Opens Razorpay · UPI, cards & netbanking · one-time, no account needed",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                )
            }
        }
    }
}

