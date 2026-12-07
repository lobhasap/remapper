package dev.lobha.remapper.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemapperScreen() {
    val context = LocalContext.current
    val config = remember { Config(context) }
    val lifecycleOwner = LocalLifecycleOwner.current

    var accessibilityOn by remember { mutableStateOf(KeyAccessibilityService.isEnabled(context)) }
    var gesturesOn by remember { mutableStateOf(config.gesturesEnabled) }
    var consumeKey by remember { mutableStateOf(config.consumeKey) }
    var haptics by remember { mutableStateOf(config.haptics) }
    var learning by remember { mutableStateOf(config.learning) }
    var pendingTrigger by remember { mutableStateOf<Trigger?>(null) }
    var appPickerFor by remember { mutableStateOf<Trigger?>(null) }

    val actions = remember {
        mutableStateMapOf<Trigger, ActionSpec>().also { map ->
            Trigger.entries.forEach { map[it] = config.actionFor(it) }
        }
    }
    val apps = remember { loadApps(context) }

    val lastTrigger by Events.lastTrigger.collectAsState()

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityOn = KeyAccessibilityService.isEnabled(context)
                learning = config.learning
                gesturesOn = config.gesturesEnabled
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
                        Text(
                            "Remapper",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "${Build.MANUFACTURER} ${Build.MODEL}",
                            fontSize = 12.sp,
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
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StatusCard(
                accessibilityOn = accessibilityOn,
                gesturesOn = gesturesOn,
                lastTrigger = lastTrigger,
                scanCode = config.scanCode,
            )

            SectionCard(
                title = "Essential Key",
                subtitle = "Hardware scan code ${config.scanCode} · ${if (consumeKey) "app owns the key" else "Nothing OS also sees it"}",
            ) {
                SettingRow(
                    title = "Accessibility service",
                    subtitle = if (accessibilityOn) {
                        "Running — the key is intercepted"
                    } else {
                        "Off — tap to enable, then turn on Remapper"
                    },
                    trailing = {
                        Text(
                            if (accessibilityOn) "ON" else "OFF",
                            color = if (accessibilityOn) Color(0xFF6EE787) else MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    },
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                SettingRow(
                    title = "Learn this key",
                    subtitle = if (learning) {
                        "Press the Essential Key now…"
                    } else {
                        "Press to re-scan the key on this build"
                    },
                    trailing = {
                        Text(
                            if (learning) "LISTENING" else "LEARN",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    },
                    onClick = {
                        config.learning = true
                        learning = true
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                SettingRow(
                    title = "Capture the press",
                    subtitle = "Stop Nothing OS from handling the key too",
                    trailing = {
                        Switch(
                            checked = consumeKey,
                            onCheckedChange = {
                                consumeKey = it
                                config.consumeKey = it
                            },
                        )
                    },
                    onClick = {
                        consumeKey = !consumeKey
                        config.consumeKey = consumeKey
                    },
                )

                Spacer(Modifier.height(6.dp))
                Trigger.entries.filter { it.group == "Essential Key" }.forEach { trigger ->
                    TriggerRow(
                        trigger = trigger,
                        action = actions[trigger] ?: ActionSpec(),
                        onClick = { pendingTrigger = trigger },
                    )
                }
            }

            SectionCard(
                title = "Motion gestures",
                subtitle = "Moto-style, straight from the sensors",
            ) {
                SettingRow(
                    title = "Gesture listener",
                    subtitle = if (gesturesOn) {
                        "Listening for chop, twist and flip"
                    } else {
                        "Off — enable to use motion gestures"
                    },
                    trailing = {
                        Switch(
                            checked = gesturesOn,
                            onCheckedChange = { checked ->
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
                            },
                        )
                    },
                    onClick = { },
                )
                Spacer(Modifier.height(6.dp))
                Trigger.entries.filter { it.group == "Motion" }.forEach { trigger ->
                    TriggerRow(
                        trigger = trigger,
                        action = actions[trigger] ?: ActionSpec(),
                        onClick = { pendingTrigger = trigger },
                    )
                }
            }

            SectionCard(title = "Feel", subtitle = null) {
                SettingRow(
                    title = "Haptic tick",
                    subtitle = "Buzz once when a trigger fires",
                    trailing = {
                        Switch(
                            checked = haptics,
                            onCheckedChange = {
                                haptics = it
                                config.haptics = it
                            },
                        )
                    },
                    onClick = {
                        haptics = !haptics
                        config.haptics = haptics
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                SettingRow(
                    title = "Reset mappings",
                    subtitle = "Back to the defaults",
                    trailing = { Text("RESET", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold) },
                    onClick = {
                        config.resetActions()
                        Trigger.entries.forEach { actions[it] = config.actionFor(it) }
                    },
                )
            }

            SectionCard(title = "Make single press yours", subtitle = "Nothing OS 4.x") {
                Text(
                    "1. Settings → Intelligence toolkit → Essential Key Settings\n" +
                        "2. Turn on \"Activate with single tap before use\"\n" +
                        "3. Come back and map single press to anything",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "No menu? Free the key over ADB once:\n" +
                        "adb shell pm disable-user --user 0 com.nothing.ntessentialspace\n" +
                        "adb shell pm disable-user --user 0 com.nothing.ntessentialrecorder",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    val triggerForDialog = pendingTrigger
    if (triggerForDialog != null) {
        ActionPickerDialog(
            trigger = triggerForDialog,
            current = actions[triggerForDialog] ?: ActionSpec(),
            onDismiss = { pendingTrigger = null },
            onPick = { type ->
                if (type == ActionType.OPEN_APP) {
                    appPickerFor = triggerForDialog
                } else {
                    applyAction(triggerForDialog, ActionSpec(type))
                }
                pendingTrigger = null
            },
        )
    }

    val triggerForApp = appPickerFor
    if (triggerForApp != null) {
        AppPickerDialog(
            apps = apps,
            onDismiss = { appPickerFor = null },
            onPick = { app ->
                applyAction(triggerForApp, ActionSpec(ActionType.OPEN_APP, app.pkg, app.label))
                appPickerFor = null
            },
        )
    }
}

// ------------------------------------------------------------------------ components

@Composable
private fun StatusCard(
    accessibilityOn: Boolean,
    gesturesOn: Boolean,
    lastTrigger: String,
    scanCode: Int,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(accessibilityOn)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (accessibilityOn) "Essential Key connected" else "Essential Key not connected",
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(gesturesOn)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (gesturesOn) "Motion gestures listening" else "Motion gestures off",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                buildString {
                    append("scanCode ")
                    append(scanCode)
                    append("  ·  ")
                    append(if (lastTrigger.isBlank()) "no trigger yet" else "last: $lastTrigger")
                },
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusDot(on: Boolean) {
    Box(
        Modifier
            .size(8.dp)
            .background(
                color = if (on) Color(0xFF6EE787) else Color(0xFF4A4A4A),
                shape = CircleShape,
            ),
    )
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String?,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit,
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
            Text(
                subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

@Composable
private fun TriggerRow(
    trigger: Trigger,
    action: ActionSpec,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(trigger.label, fontSize = 14.sp)
            Text(
                trigger.hint,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            action.display,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            color = if (action.type == ActionType.NONE) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.primary
            },
        )
    }
}

@Composable
private fun ActionPickerDialog(
    trigger: Trigger,
    current: ActionSpec,
    onDismiss: () -> Unit,
    onPick: (ActionType) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(trigger.label) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                ActionType.entries.forEach { type ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(type) }
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(type.label, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (type == current.type) {
                            Text(
                                "✓",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 14.sp,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

@Composable
private fun AppPickerDialog(
    apps: List<AppEntry>,
    onDismiss: () -> Unit,
    onPick: (AppEntry) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, apps) {
        if (query.isBlank()) apps else apps.filter { it.label.contains(query, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open an app") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search apps") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(
                    Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    filtered.forEach { app ->
                        Text(
                            app.label,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(app) }
                                .padding(vertical = 11.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

private data class AppEntry(val label: String, val pkg: String)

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
