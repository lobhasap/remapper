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

private const val ESSENTIAL_SPACE = "com.nothing.ntessentialspace"
private const val ESSENTIAL_RECORDER = "com.nothing.ntessentialrecorder"
private const val GRANT_COMMAND =
    "adb shell pm grant dev.lobha.remapper android.permission.WRITE_SECURE_SETTINGS"

@Composable
fun RemapperScreen() {
    val context = LocalContext.current
    val state = remember {
        RemapperState(
            store = ConfigSettingsStore(Config(context)),
            gestures = AndroidGestureControl(context),
            accessibilityEnabled = { KeyAccessibilityService.isEnabled(context) },
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current

    val settings by state.settings.collectAsState()
    val actions by state.actions.collectAsState()
    val accessibilityOn by state.accessibilityOn.collectAsState()
    val gesturesRunning by state.gesturesRunning.collectAsState()
    val gesturesPaused by Events.gesturesPaused.collectAsState()
    val learning by state.learning.collectAsState()
    val scanCode by state.scanCode.collectAsState()
    val lastTrigger by Events.lastTrigger.collectAsState()
    val recentTriggers by Events.recentTriggers.collectAsState()
    val lastKey by Events.lastKey.collectAsState()

    var dndAccess by remember { mutableStateOf(hasDndAccess(context)) }
    var canWriteSettings by remember { mutableStateOf(canWriteSecureSettings(context)) }
    var usageAccess by remember { mutableStateOf(ForegroundPackage.hasUsageAccess(context)) }
    var watchPickerOpen by remember { mutableStateOf(false) }
    var autoAddMessage by remember { mutableStateOf<String?>(null) }
    var pendingTrigger by remember { mutableStateOf<Trigger?>(null) }
    var appPickerFor by remember { mutableStateOf<Trigger?>(null) }
    var packages by remember { mutableStateOf(packageStates(context)) }

    val apps = remember { loadApps(context) }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                state.refresh()
                dndAccess = hasDndAccess(context)
                canWriteSettings = canWriteSecureSettings(context)
                usageAccess = ForegroundPackage.hasUsageAccess(context)
                packages = packageStates(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 10.dp, bottom = 44.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            HeroCard(
                accessibilityOn = accessibilityOn,
                gesturesRunning = gesturesRunning,
                gesturesPaused = gesturesPaused,
                lastTrigger = lastTrigger,
                recentTriggers = recentTriggers,
                scanCode = scanCode,
            )

            SectionCard(
                index = "01",
                title = "Essential Key",
                meta = "SCAN $scanCode",
                subtitle = "scanCode $scanCode · " +
                    if (settings.consumeKey) "app owns the press" else "Nothing OS also sees it",
            ) {
                ServiceRow(
                    title = "Accessibility service",
                    subtitle = if (accessibilityOn) "Intercepting the key" else "Tap to enable in Settings",
                    value = if (accessibilityOn) "ON" else "OFF",
                    valueColor = if (accessibilityOn) goodColor() else MaterialTheme.colorScheme.primary,
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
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
                    subtitle = if (canWriteSettings) {
                        "Restores the key service after an update or reboot"
                    } else {
                        "Needs a one-time ADB grant"
                    },
                    checked = settings.keepAccessibility,
                ) { state.setKeepAccessibility(it) }
                AnimatedVisibility(
                    visible = settings.keepAccessibility && !canWriteSettings,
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
                        TextButton(onClick = { clipboard.setText(AnnotatedString(GRANT_COMMAND)) }) {
                            Text("Copy command", fontSize = 12.sp)
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Trigger.keyTriggers().forEach { trigger ->
                    TriggerCard(
                        trigger = trigger,
                        action = actions[trigger] ?: ActionSpec(),
                        onClick = { pendingTrigger = trigger },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            SectionCard(
                index = "02",
                title = "Motion gestures",
                meta = when {
                    gesturesPaused -> "PAUSED"
                    gesturesRunning -> "LISTENING"
                    settings.gesturesEnabled -> "STARTING"
                    else -> "OFF"
                },
                subtitle = "Moto-style, straight from the sensors",
            ) {
                SwitchRow(
                    title = "Gesture listener",
                    subtitle = when {
                        gesturesPaused -> "Paused to save battery"
                        gesturesRunning -> "Listening for chop, twist and flip"
                        settings.gesturesEnabled -> "Starting…"
                        else -> "Off"
                    },
                    checked = settings.gesturesEnabled,
                ) { checked ->
                    if (checked &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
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
                        action = actions[trigger] ?: ActionSpec(),
                        onClick = { pendingTrigger = trigger },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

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
                    subtitle = if (dndAccess) {
                        "Ring cycle can reach silent"
                    } else {
                        "Tap to allow ring cycle to reach silent"
                    },
                    value = if (dndAccess) "ON" else "OFF",
                    valueColor = if (dndAccess) goodColor() else MaterialTheme.colorScheme.primary,
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    },
                )
            }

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
                        range = BatteryPolicy.MIN_PERCENT.toFloat()..
                            BatteryPolicy.MAX_PERCENT.toFloat(),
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
                        TextButton(onClick = { clipboard.setText(AnnotatedString(GRANT_COMMAND)) }) {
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
                        subtitle = if (usageAccess) {
                            "Gesture listener brings the key back afterwards"
                        } else {
                            "Tap to allow, so the key returns by itself"
                        },
                        value = if (usageAccess) "ON" else "OFF",
                        valueColor = if (usageAccess) goodColor() else MaterialTheme.colorScheme.primary,
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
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
                                    apps.firstOrNull { it.pkg == pkg }?.label ?: pkg,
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
                    OutlineAction("Add an app") { watchPickerOpen = true }
                    Spacer(Modifier.height(8.dp))
                    OutlineAction("Auto-add payment apps") {
                            val found = PaymentAppDetector.detect(context)
                            val added = found - settings.paymentGuardApps
                            state.addWatchPackages(found)
                            autoAddMessage = when {
                                found.isEmpty() -> "No payment apps found on this phone"
                                added.isEmpty() ->
                                    "All ${found.size} payment app(s) already in the list"

                                else -> "Added ${added.size} payment app(s) from this phone"
                            }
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
                        val handled = if (accessibilityOn) {
                            AccessibilityKeeper.pause(context)
                        } else {
                            AccessibilityKeeper.resume(context)
                        }
                        if (!handled) {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                        state.refresh()
                        canWriteSettings = canWriteSecureSettings(context)
                    },
                )
                Text(
                    "Or add the \"Remapper key\" tile in Quick Settings for the same toggle.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(
                index = "07",
                title = "Key test",
                subtitle = "Live hardware events — nothing is fired",
            ) {
                val key = lastKey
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
                        "LAST ACTION · ${lastTrigger.ifBlank { "none" }}".uppercase(),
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
                OutlineAction(if (learning) "Listening… press the key" else "Learn this key") {
                    state.startLearning()
                }
            }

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
                    clipboard.setText(
                        AnnotatedString(
                            "adb shell pm disable-user --user 0 $ESSENTIAL_SPACE\n" +
                                "adb shell pm disable-user --user 0 $ESSENTIAL_RECORDER",
                        ),
                    )
                }) {
                    Text("Copy commands", fontSize = 12.sp)
                }
            }

            SectionCard(index = "09", title = "Reset", subtitle = null) {
                ServiceRow(
                    title = "Restore defaults",
                    subtitle = "Every trigger back to stock",
                    value = "RESET",
                    valueColor = MaterialTheme.colorScheme.primary,
                    onClick = state::resetActions,
                )
            }
        }
    }

    val triggerForSheet = pendingTrigger
    if (triggerForSheet != null) {
        ActionSheet(
            trigger = triggerForSheet,
            current = actions[triggerForSheet] ?: ActionSpec(),
            onDismiss = { pendingTrigger = null },
            onPick = { type ->
                when (type.picker) {
                    Picker.APP -> appPickerFor = triggerForSheet
                    Picker.NONE -> state.setAction(triggerForSheet, ActionSpec(type))
                }
                pendingTrigger = null
            },
        )
    }

    val triggerForApp = appPickerFor
    if (triggerForApp != null) {
        AppSheet(
            apps = apps,
            onDismiss = { appPickerFor = null },
            onPick = { app ->
                state.setAction(triggerForApp, ActionSpec(ActionType.OPEN_APP, ActionParams.App(app.pkg, app.label)))
                appPickerFor = null
            },
        )
    }

    if (watchPickerOpen) {
        AppSheet(
            title = "Add a payment app",
            apps = apps,
            onDismiss = { watchPickerOpen = false },
            onPick = { app ->
                state.addWatchPackage(app.pkg)
                watchPickerOpen = false
            },
        )
    }
}

// --------------------------------------------------------------------------- sections

/** The one outlined button style: hairline border, red label, generous padding. */
@Composable
private fun OutlineAction(text: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary,
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 16.dp,
            vertical = 10.dp,
        ),
    ) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp)
    }
}

/** Dot-matrix digits for instrument-style numeric readouts (hero scan code). */
@Composable
private fun DotDigits(value: Int, color: Color, label: String = "Scan code $value") {
    val patterns = mapOf(
        '0' to listOf("111", "101", "101", "101", "111"),
        '1' to listOf("010", "110", "010", "010", "111"),
        '2' to listOf("111", "001", "111", "100", "111"),
        '3' to listOf("111", "001", "111", "001", "111"),
        '4' to listOf("101", "101", "111", "001", "001"),
        '5' to listOf("111", "100", "111", "001", "111"),
        '6' to listOf("111", "100", "111", "101", "111"),
        '7' to listOf("111", "001", "001", "010", "010"),
        '8' to listOf("111", "101", "111", "101", "111"),
        '9' to listOf("111", "101", "111", "001", "111"),
    )
    val digits = value.toString()
    val pitch = 3.4.dp
    Canvas(
        Modifier
            .size(width = pitch * (digits.length * 4 - 1), height = pitch * 5)
            .semantics { contentDescription = label },
    ) {
        val step = pitch.toPx()
        val r = 1.15.dp.toPx()
        digits.forEachIndexed { digitIndex, ch ->
            val pattern = patterns[ch] ?: patterns.getValue('0')
            pattern.forEachIndexed { row, bits ->
                bits.forEachIndexed { col, bit ->
                    if (bit == '1') {
                        drawCircle(
                            color,
                            r,
                            Offset(((digitIndex * 4) + col) * step + step / 2, row * step + step / 2),
                        )
                    }
                }
            }
        }
    }
}

/** The app name rendered as a dot-matrix wordmark, like Nothing's own type. */
@Composable
private fun DotWordmark() {
    val glyphs = mapOf(
        'R' to listOf("11110", "10001", "10001", "11110", "10100", "10010", "10001"),
        'E' to listOf("11111", "10000", "10000", "11110", "10000", "10000", "11111"),
        'M' to listOf("10001", "11011", "10101", "10101", "10001", "10001", "10001"),
        'A' to listOf("01110", "10001", "10001", "11111", "10001", "10001", "10001"),
        'P' to listOf("11110", "10001", "10001", "11110", "10000", "10000", "10000"),
    )
    val word = "REMAPPER"
    val pitch = 3.6.dp
    val color = MaterialTheme.colorScheme.onSurface
    Canvas(
        Modifier
            .size(width = pitch * (word.length * 6 - 1), height = pitch * 7)
            .semantics { contentDescription = "Remapper" },
    ) {
        val step = pitch.toPx()
        val r = 1.35.dp.toPx()
        word.forEachIndexed { letterIndex, ch ->
            val glyph = glyphs.getValue(ch)
            glyph.forEachIndexed { row, bits ->
                bits.forEachIndexed { col, bit ->
                    if (bit == '1') {
                        drawCircle(
                            color,
                            r,
                            Offset(((letterIndex * 6) + col) * step + step / 2, row * step + step / 2),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroCard(
    accessibilityOn: Boolean,
    gesturesRunning: Boolean,
    gesturesPaused: Boolean,
    lastTrigger: String,
    recentTriggers: List<TriggerEvent> = emptyList(),
    scanCode: Int,
) {
    // The hero dot matrix brightens briefly whenever a trigger fires.
    val keyPulse = remember { Animatable(0f) }
    LaunchedEffect(lastTrigger) {
        if (lastTrigger.isNotBlank()) {
            keyPulse.snapTo(1f)
            keyPulse.animateTo(0f, tween(650))
        }
    }
    // One welcoming flash when the hero first appears.
    LaunchedEffect(Unit) {
        delay(350)
        keyPulse.snapTo(1f)
        keyPulse.animateTo(0f, tween(650))
    }
    val ink = MaterialTheme.colorScheme.onSurface

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    colors = if (isSystemInDarkTheme()) {
                        listOf(Color(0xFF1E1E1E), Color(0xFF0B0B0B))
                    } else {
                        listOf(Color.White, Color(0xFFE9E9E9))
                    },
                ),
            )
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f), RoundedCornerShape(24.dp)),
    ) {
        // Faint red aura behind the dot matrix, like a backlit Nothing glyph.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(220.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(
                                alpha = if (isSystemInDarkTheme()) 0.16f else 0.10f,
                            ),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        // Light mode only: a faint blueprint grid behind the hero content,
        // like graph paper on a technical drawing.
        if (!isSystemInDarkTheme()) {
            Canvas(Modifier.matchParentSize()) {
                val step = 26.dp.toPx()
                val gridColor = ink.copy(alpha = 0.05f)
                var x = step
                while (x < size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                    x += step
                }
                var y = step
                while (y < size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    y += step
                }
            }
        }
        // Nothing-style dot field in the corner. A faint grid sits underneath;
        // the pattern for the last fired trigger lights up dot by dot, then
        // settles. Idle shows a quiet four-dot mark.
        Canvas(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(width = 118.dp, height = 76.dp)
                .padding(top = 14.dp, end = 14.dp)
                .semantics {
                    contentDescription =
                        "Last trigger pattern: ${lastTrigger.ifBlank { "idle" }}"
                },
        ) {
            val gridAlpha = 0.13f + keyPulse.value * 0.10f
            val gap = 9.dp.toPx()
            var y = gap / 2
            while (y < size.height) {
                var x = gap / 2
                while (x < size.width) {
                    drawCircle(
                        color = ink.copy(alpha = gridAlpha),
                        radius = 1.5.dp.toPx(),
                        center = Offset(x, y),
                    )
                    x += gap
                }
                y += gap
            }

            val cx = size.width / 2f
            val cy = size.height / 2f
            var order = 0
            fun patternDot(dx: Float, dy: Float) {
                // Dots light up in order as the pulse decays, then settle dim.
                val wave = (1f - keyPulse.value) * 1.6f - order * 0.18f
                val alpha = 0.45f + 0.55f * wave.coerceIn(0f, 1f)
                drawCircle(
                    ink.copy(alpha = alpha),
                    radius = 2.6.dp.toPx(),
                    center = Offset(cx + dx, cy + dy),
                )
                order++
            }

            val identity = recentTriggers.firstOrNull()?.identity
            when (identity) {
                null -> {
                    patternDot(-5.dp.toPx(), -5.dp.toPx())
                    patternDot(5.dp.toPx(), -5.dp.toPx())
                    patternDot(-5.dp.toPx(), 5.dp.toPx())
                    patternDot(5.dp.toPx(), 5.dp.toPx())
                }

                TriggerIdentity.CameraShutter -> {
                    for ((dx, dy) in listOf(
                        9f to 0f, 6.4f to 6.4f, 0f to 9f, -6.4f to 6.4f,
                        -9f to 0f, -6.4f to -6.4f, 0f to -9f, 6.4f to -6.4f,
                    )) {
                        patternDot(dx.dp.toPx(), dy.dp.toPx())
                    }
                }

                is TriggerIdentity.Fired -> when (identity.trigger) {
                    Trigger.KEY_SINGLE -> patternDot(0f, 0f)

                    Trigger.KEY_DOUBLE -> {
                        patternDot(-7.dp.toPx(), 0f)
                        patternDot(7.dp.toPx(), 0f)
                    }

                    Trigger.KEY_TRIPLE -> {
                        patternDot(-9.dp.toPx(), 0f)
                        patternDot(0f, 0f)
                        patternDot(9.dp.toPx(), 0f)
                    }

                    Trigger.KEY_LONG -> {
                        patternDot(-7.dp.toPx(), 0f)
                        patternDot(0f, 0f)
                        patternDot(7.dp.toPx(), 0f)
                    }

                    Trigger.GESTURE_CHOP -> {
                        patternDot(-6.dp.toPx(), -6.dp.toPx())
                        patternDot(6.dp.toPx(), -6.dp.toPx())
                        patternDot(-6.dp.toPx(), 6.dp.toPx())
                        patternDot(6.dp.toPx(), 6.dp.toPx())
                    }

                    Trigger.GESTURE_TWIST -> {
                        for ((dx, dy) in listOf(
                            11f to 0f, 5.5f to 9.5f, -5.5f to 9.5f,
                            -11f to 0f, -5.5f to -9.5f, 5.5f to -9.5f,
                        )) {
                            patternDot(dx.dp.toPx(), dy.dp.toPx())
                        }
                    }

                    Trigger.GESTURE_FLIP -> {
                        patternDot(-8.dp.toPx(), 6.dp.toPx())
                        patternDot(0f, 6.dp.toPx())
                        patternDot(8.dp.toPx(), 6.dp.toPx())
                    }
                }
            }
        }

        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(1.dp)),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${Build.MANUFACTURER} ${Build.MODEL}".uppercase(),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        letterSpacing = 2.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                DotWordmark()
                Spacer(Modifier.height(6.dp))
                Text(
                    "Essential Key + motion gestures",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(
                    label = "Essential Key",
                    on = accessibilityOn,
                    state = if (accessibilityOn) "Connected" else "Off",
                )
                StatusPill(
                    label = "Motion gestures",
                    on = gesturesRunning && !gesturesPaused,
                    state = when {
                        gesturesPaused -> "Paused"
                        gesturesRunning -> "Listening"
                        else -> "Off"
                    },
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "SCAN",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(7.dp))
                    DotDigits(scanCode, MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "LAST · ${lastTrigger.ifBlank { "none" }}".uppercase(),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (lastTrigger.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }

            if (recentTriggers.isNotEmpty()) {
                val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                val alphas = listOf(0.85f, 0.5f, 0.32f)
                Column(
                    modifier = Modifier.animateContentSize(),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    recentTriggers.take(3).forEachIndexed { index, event ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                timeFormat.format(Date(event.at)),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                event.label.uppercase(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                letterSpacing = 0.8.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(
                                    alpha = alphas.getOrElse(index) { 0.32f },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(label: String, on: Boolean, state: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(100))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(100))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(on)
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        Text(
            state.uppercase(),
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = if (on) goodColor() else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionCard(
    index: String,
    title: String,
    subtitle: String?,
    meta: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                index,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(width = 3.dp, height = 14.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
            )
            Spacer(Modifier.width(9.dp))
            Text(
                title.uppercase(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.8.sp,
            )
            if (meta != null) {
                Spacer(Modifier.weight(1f))
                Text(
                    meta,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = if (meta == "PAUSED") {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 32.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp), content = content)
        }
    }
}

@Composable
private fun Divider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(vertical = 6.dp),
    )
}

@Composable
private fun ServiceRow(
    title: String,
    subtitle: String,
    value: String,
    valueColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(100))
                .background(valueColor.copy(alpha = 0.10f))
                .border(1.dp, valueColor.copy(alpha = 0.28f), RoundedCornerShape(100))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                value,
                color = valueColor,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.sp,
            )
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onChecked(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            colors = if (isSystemInDarkTheme()) {
                SwitchDefaults.colors(
                    checkedThumbColor = Color.Black,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    checkedBorderColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = Color(0xFF8A8A8A),
                    uncheckedTrackColor = Color(0xFF232323),
                    uncheckedBorderColor = Color(0xFF3A3A3A),
                )
            } else {
                SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    checkedBorderColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = Color(0xFFDDDDDD),
                    uncheckedBorderColor = Color(0xFFC6C6C6),
                )
            },
        )
    }
}

@Composable
private fun SettingSlider(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(100))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                val numeric = valueText.filter { it.isDigit() }.toIntOrNull()
                if (numeric != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DotDigits(
                            numeric,
                            MaterialTheme.colorScheme.primary,
                            label = valueText,
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            "%",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    Text(
                        valueText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            repeat(9) { tick ->
                val tickValue = range.start + (tick / 8f) * (range.endInclusive - range.start)
                Box(
                    Modifier
                        .size(width = 2.dp, height = 5.dp)
                        .clip(RoundedCornerShape(100))
                        .background(
                            if (value >= tickValue) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                            },
                        ),
                )
            }
        }
    }
}

@Composable
private fun TriggerGlyph(trigger: Trigger, color: Color) {
    Canvas(Modifier.size(22.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val sw = 1.7.dp.toPx()
        fun dot(x: Float, y: Float, r: Float) = drawCircle(color, r, Offset(x, y))

        when (trigger) {
            Trigger.KEY_SINGLE -> dot(cx, cy, 4.dp.toPx())

            Trigger.KEY_DOUBLE -> {
                dot(cx - 6.dp.toPx(), cy, 3.2.dp.toPx())
                dot(cx + 6.dp.toPx(), cy, 3.2.dp.toPx())
            }

            Trigger.KEY_TRIPLE -> {
                dot(cx - 7.5.dp.toPx(), cy, 2.8.dp.toPx())
                dot(cx, cy, 2.8.dp.toPx())
                dot(cx + 7.5.dp.toPx(), cy, 2.8.dp.toPx())
            }

            Trigger.KEY_LONG -> {
                dot(cx - 4.dp.toPx(), cy, 3.4.dp.toPx())
                drawLine(
                    color,
                    Offset(cx, cy),
                    Offset(cx + 8.dp.toPx(), cy),
                    sw,
                    StrokeCap.Round,
                )
            }

            Trigger.GESTURE_CHOP -> {
                for (dx in listOf(-5.dp.toPx(), 5.dp.toPx())) {
                    drawLine(
                        color,
                        Offset(cx + dx, 6.dp.toPx()),
                        Offset(cx + dx, 16.dp.toPx()),
                        2.dp.toPx(),
                        StrokeCap.Round,
                    )
                    dot(cx + dx, 3.5.dp.toPx(), 1.6.dp.toPx())
                }
            }

            Trigger.GESTURE_TWIST -> {
                drawArc(
                    color = color,
                    startAngle = -70f,
                    sweepAngle = 220f,
                    useCenter = false,
                    topLeft = Offset(4.dp.toPx(), 4.dp.toPx()),
                    size = Size(14.dp.toPx(), 14.dp.toPx()),
                    style = Stroke(sw, cap = StrokeCap.Round),
                )
                dot(cx + 2.4.dp.toPx(), cy - 6.6.dp.toPx(), 2.dp.toPx())
                dot(cx - 6.1.dp.toPx(), cy + 3.5.dp.toPx(), 2.dp.toPx())
            }

            Trigger.GESTURE_FLIP -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(cx - 7.dp.toPx(), 9.dp.toPx()),
                    size = Size(14.dp.toPx(), 7.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                    style = Stroke(sw),
                )
                drawLine(
                    color,
                    Offset(cx, 2.dp.toPx()),
                    Offset(cx, 6.dp.toPx()),
                    sw,
                    StrokeCap.Round,
                )
                dot(cx, 18.5.dp.toPx(), 1.8.dp.toPx())
            }
        }
    }
}

@Composable
private fun TriggerCard(
    trigger: Trigger,
    action: ActionSpec,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val settle by animateFloatAsState(
        if (pressed) 0.97f else 1f,
        tween(120),
        label = "keycap",
    )
    Surface(
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f),
        shape = shape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .graphicsLayer {
                scaleX = settle
                scaleY = settle
                translationY = if (pressed) 1.5.dp.toPx() else 0f
            }
            .clickable(interactionSource = interaction, indication = ripple()) { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        RoundedCornerShape(12.dp),
                    )
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                        RoundedCornerShape(12.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                TriggerGlyph(trigger, MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(trigger.label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(1.dp))
                Text(
                    trigger.hint,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                action.display,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                color = if (action.type == ActionType.NONE) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.055f), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("›", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PackageRow(label: String, packageName: String, enabled: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(!enabled)
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(
            if (enabled) "INSTALLED" else "DISABLED",
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else goodColor(),
        )
    }
}

@Composable
private fun StatusDot(on: Boolean) {
    val color = if (on) goodColor() else Color(0xFF4A4A4A)
    val pulse by rememberInfiniteTransition(label = "statusPulse").animateFloat(
        initialValue = 0.25f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "statusPulseAlpha",
    )
    Box(Modifier.size(10.dp), contentAlignment = Alignment.Center) {
        if (on) {
            Box(Modifier.size(10.dp).background(color.copy(alpha = pulse * 0.35f), CircleShape))
        }
        Box(Modifier.size(6.dp).background(color, CircleShape))
    }
}

// --------------------------------------------------------------------------- pickers

@Composable
private fun ActionSheet(
    trigger: Trigger,
    current: ActionSpec,
    onDismiss: () -> Unit,
    onPick: (ActionType) -> Unit,
) {
    PickerSheet(
        title = trigger.label,
        subtitle = trigger.hint,
        placeholder = "> Search actions",
        groups = ActionType.categories.mapIndexed { index, category ->
            PickerGroup(
                "${(index + 1).toString().padStart(2, '0')} · $category",
                ActionType.entries.filter { it.category == category },
            )
        },
        searchText = { it.label },
        onDismiss = onDismiss,
        onPick = onPick,
    ) { type ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                type.label,
                fontSize = 15.sp,
                fontWeight = if (type == current.type) FontWeight.SemiBold else FontWeight.Normal,
                color = if (type == current.type) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f),
            )
            if (type == current.type) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "✓",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppSheet(
    apps: List<AppEntry>,
    onDismiss: () -> Unit,
    onPick: (AppEntry) -> Unit,
    title: String = "Open an app",
) {
    PickerSheet(
        title = title,
        placeholder = "> Search apps",
        groups = listOf(PickerGroup(null, apps)),
        searchText = { it.label },
        onDismiss = onDismiss,
        onPick = onPick,
    ) { app ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(app.label, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(
                "›",
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// --------------------------------------------------------------------------- helpers

private data class AppEntry(val label: String, val pkg: String)

private data class PackageStates(val space: Boolean, val recorder: Boolean)

private fun hasDndAccess(context: Context): Boolean =
    context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

private fun canWriteSecureSettings(context: Context): Boolean =
    ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.WRITE_SECURE_SETTINGS,
    ) == PackageManager.PERMISSION_GRANTED

private fun packageStates(context: Context) = PackageStates(
    space = isEnabled(context, ESSENTIAL_SPACE),
    recorder = isEnabled(context, ESSENTIAL_RECORDER),
)

private fun isEnabled(context: Context, pkg: String): Boolean = try {
    context.packageManager.getApplicationInfo(pkg, 0).enabled
} catch (_: PackageManager.NameNotFoundException) {
    false
}

private fun openAppInfo(context: Context, pkg: String) {
    context.startActivity(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$pkg"),
        ),
    )
}

private fun loadApps(context: Context): List<AppEntry> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return context.packageManager
        .queryIntentActivities(intent, 0)
        .mapNotNull { info ->
            val activity = info.activityInfo ?: return@mapNotNull null
            AppEntry(
                label = info.loadLabel(context.packageManager).toString(),
                pkg = activity.packageName,
            )
        }
        .distinctBy { it.pkg }
        .sortedBy { it.label.lowercase() }
}
