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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Config
import dev.lobha.remapper.Events
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.service.GestureService
import dev.lobha.remapper.service.KeyAccessibilityService

private const val ESSENTIAL_SPACE = "com.nothing.ntessentialspace"
private const val ESSENTIAL_RECORDER = "com.nothing.ntessentialrecorder"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemapperScreen() {
    val context = LocalContext.current
    val config = remember { Config(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current

    var accessibilityOn by remember { mutableStateOf(KeyAccessibilityService.isEnabled(context)) }
    var gesturesOn by remember { mutableStateOf(config.gesturesEnabled) }
    var consumeKey by remember { mutableStateOf(config.consumeKey) }
    var cameraShutter by remember { mutableStateOf(config.cameraShutterMode) }
    var onlyWhenUnlocked by remember { mutableStateOf(config.onlyWhenUnlocked) }
    var hapticStrength by remember { mutableStateOf(config.hapticStrength) }
    var chopSensitivity by remember { mutableFloatStateOf(config.chopSensitivity) }
    var twistSensitivity by remember { mutableFloatStateOf(config.twistSensitivity) }
    var dndAccess by remember { mutableStateOf(hasDndAccess(context)) }
    var learning by remember { mutableStateOf(config.learning) }
    var pendingTrigger by remember { mutableStateOf<Trigger?>(null) }
    var appPickerFor by remember { mutableStateOf<Trigger?>(null) }
    var packages by remember { mutableStateOf(packageStates(context)) }

    val actions = remember {
        mutableStateMapOf<Trigger, ActionSpec>().also { map ->
            Trigger.entries.forEach { map[it] = config.actionFor(it) }
        }
    }
    val apps = remember { loadApps(context) }

    val lastTrigger by Events.lastTrigger.collectAsState()
    val gesturesRunning by Events.gesturesRunning.collectAsState()
    val lastKey by Events.lastKey.collectAsState()

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityOn = KeyAccessibilityService.isEnabled(context)
                learning = config.learning
                gesturesOn = config.gesturesEnabled
                onlyWhenUnlocked = config.onlyWhenUnlocked
                hapticStrength = config.hapticStrength
                cameraShutter = config.cameraShutterMode
                chopSensitivity = config.chopSensitivity
                twistSensitivity = config.twistSensitivity
                dndAccess = hasDndAccess(context)
                packages = packageStates(context)
                if (config.gesturesEnabled && !GestureService.running) {
                    GestureService.start(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun applyAction(trigger: Trigger, spec: ActionSpec) {
        actions[trigger] = spec
        config.setAction(trigger, spec)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Remapper", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${Build.MANUFACTURER} ${Build.MODEL} · Nothing OS",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HeroCard(
                accessibilityOn = accessibilityOn,
                gesturesRunning = gesturesRunning,
                lastTrigger = lastTrigger,
                scanCode = config.scanCode,
            )

            SectionCard(
                title = "Essential Key",
                subtitle = "scanCode ${config.scanCode} · " +
                    if (consumeKey) "app owns the press" else "Nothing OS also sees it",
            ) {
                ServiceRow(
                    title = "Accessibility service",
                    subtitle = if (accessibilityOn) "Intercepting the key" else "Tap to enable in Settings",
                    value = if (accessibilityOn) "ON" else "OFF",
                    valueColor = if (accessibilityOn) Good else MaterialTheme.colorScheme.primary,
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                )
                Divider()
                SwitchRow(
                    title = "Capture the press",
                    subtitle = "Stop Nothing OS handling the key too",
                    checked = consumeKey,
                ) {
                    consumeKey = it
                    config.consumeKey = it
                }
                Divider()
                SwitchRow(
                    title = "Camera shutter",
                    subtitle = "While a camera is open, the key takes the photo",
                    checked = cameraShutter,
                ) {
                    cameraShutter = it
                    config.cameraShutterMode = it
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
                title = "Motion gestures",
                subtitle = "Moto-style, straight from the sensors",
            ) {
                SwitchRow(
                    title = "Gesture listener",
                    subtitle = when {
                        gesturesRunning -> "Listening for chop, twist and flip"
                        gesturesOn -> "Starting…"
                        else -> "Off"
                    },
                    checked = gesturesOn,
                ) { checked ->
                    gesturesOn = checked
                    config.gesturesEnabled = checked
                    if (checked) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        GestureService.start(context)
                    } else {
                        GestureService.stop(context)
                    }
                }

                Spacer(Modifier.height(8.dp))
                Divider()
                SensitivitySlider(
                    label = "Chop sensitivity",
                    value = chopSensitivity,
                    onChange = {
                        chopSensitivity = it
                        config.chopSensitivity = it
                        GestureService.updateSensitivity(it, twistSensitivity)
                    },
                )
                SensitivitySlider(
                    label = "Twist sensitivity",
                    value = twistSensitivity,
                    onChange = {
                        twistSensitivity = it
                        config.twistSensitivity = it
                        GestureService.updateSensitivity(chopSensitivity, it)
                    },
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

            SectionCard(title = "Feel", subtitle = null) {
                Text("Haptic tick", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    "A short buzz when a trigger fires",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Off" to 0, "Light" to 1, "Medium" to 2, "Strong" to 3)
                        .forEach { (label, value) ->
                            FilterChip(
                                selected = hapticStrength == value,
                                onClick = {
                                    hapticStrength = value
                                    config.hapticStrength = value
                                },
                                label = { Text(label, fontSize = 12.sp) },
                            )
                        }
                }
                Divider()
                SwitchRow(
                    title = "Ignore key when locked",
                    subtitle = "Blocks pocket presses — chop and twist still work",
                    checked = onlyWhenUnlocked,
                ) {
                    onlyWhenUnlocked = it
                    config.onlyWhenUnlocked = it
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
                    valueColor = if (dndAccess) Good else MaterialTheme.colorScheme.primary,
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    },
                )
            }

            SectionCard(
                title = "Key test",
                subtitle = "Live hardware events — nothing is fired",
            ) {
                val key = lastKey
                Text(
                    text = if (key == null) {
                        "Press the Essential Key…"
                    } else {
                        "scan ${key.scanCode}  code ${key.keyCode}\n" +
                            "device ${key.deviceId}  ${if (key.action == 0) "DOWN" else "UP"}"
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Last action: ${lastTrigger.ifBlank { "—" }}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        config.learning = true
                        learning = true
                    }) {
                        Text(if (learning) "Listening… press the key" else "Learn this key", fontSize = 12.sp)
                    }
                }
            }

            SectionCard(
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
                    OutlinedButton(onClick = { openAppInfo(context, ESSENTIAL_SPACE) }) {
                        Text("Space info", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { openAppInfo(context, ESSENTIAL_RECORDER) }) {
                        Text("Recorder info", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "adb shell pm disable-user --user 0 $ESSENTIAL_SPACE\n" +
                        "adb shell pm disable-user --user 0 $ESSENTIAL_RECORDER",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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

            SectionCard(title = "Reset", subtitle = null) {
                ServiceRow(
                    title = "Restore defaults",
                    subtitle = "Every trigger back to stock",
                    value = "RESET",
                    valueColor = MaterialTheme.colorScheme.primary,
                    onClick = {
                        config.resetActions()
                        Trigger.entries.forEach { actions[it] = config.actionFor(it) }
                    },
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
                if (type == ActionType.OPEN_APP) {
                    appPickerFor = triggerForSheet
                } else {
                    applyAction(triggerForSheet, ActionSpec(type))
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
                applyAction(triggerForApp, ActionSpec(ActionType.OPEN_APP, app.pkg, app.label))
                appPickerFor = null
            },
        )
    }
}

// --------------------------------------------------------------------------- sections

@Composable
private fun HeroCard(
    accessibilityOn: Boolean,
    gesturesRunning: Boolean,
    lastTrigger: String,
    scanCode: Int,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(accessibilityOn)
                Spacer(Modifier.width(10.dp))
                Text("Essential Key", fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(
                    if (accessibilityOn) "CONNECTED" else "OFF",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (accessibilityOn) Good else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(gesturesRunning)
                Spacer(Modifier.width(10.dp))
                Text("Motion gestures", fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(
                    if (gesturesRunning) "LISTENING" else "OFF",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (gesturesRunning) Good else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Text(
                "scanCode $scanCode  ·  last: ${lastTrigger.ifBlank { "—" }}",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String?,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun Divider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(vertical = 2.dp),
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
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Text(value, color = valueColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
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
            .clickable { onChecked(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
private fun SensitivitySlider(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(
                "${(value * 100).toInt()}%",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0.6f..1.8f,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun TriggerCard(
    trigger: Trigger,
    action: ActionSpec,
    onClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    trigger.badge,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(trigger.label, fontSize = 14.sp)
                Text(
                    trigger.hint,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                action.display,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.End,
                color = if (action.type == ActionType.NONE) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
            Spacer(Modifier.width(6.dp))
            Text("›", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else Good,
        )
    }
}

@Composable
private fun StatusDot(on: Boolean) {
    Box(
        Modifier
            .size(8.dp)
            .background(
                color = if (on) Good else Color(0xFF4A4A4A),
                shape = CircleShape,
            ),
    )
}

// --------------------------------------------------------------------------- pickers

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionSheet(
    trigger: Trigger,
    current: ActionSpec,
    onDismiss: () -> Unit,
    onPick: (ActionType) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(trigger.label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(
                trigger.hint,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search actions") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                ActionType.categories.forEach { category ->
                    val entries = ActionType.entries
                        .filter { it.category == category }
                        .filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
                    if (entries.isEmpty()) return@forEach
                    Text(
                        category.uppercase(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                    )
                    entries.forEach { type ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(type) }
                                .padding(vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(type.label, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            if (type == current.type) {
                                Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppSheet(
    apps: List<AppEntry>,
    onDismiss: () -> Unit,
    onPick: (AppEntry) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val filtered = remember(query, apps) {
        if (query.isBlank()) apps else apps.filter { it.label.contains(query, ignoreCase = true) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("Open an app", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search apps") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                items(filtered, key = { it.pkg }) { app ->
                    Text(
                        app.label,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(app) }
                            .padding(vertical = 12.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// --------------------------------------------------------------------------- helpers

private val Good = Color(0xFF6EE787)

private data class AppEntry(val label: String, val pkg: String)

private data class PackageStates(val space: Boolean, val recorder: Boolean)

private fun hasDndAccess(context: Context): Boolean =
    context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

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
