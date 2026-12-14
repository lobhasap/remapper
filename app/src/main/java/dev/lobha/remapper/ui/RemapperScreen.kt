package dev.lobha.remapper.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.lobha.remapper.ActionParams
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Config
import dev.lobha.remapper.service.AppRuntime
import dev.lobha.remapper.service.GestureStatus
import dev.lobha.remapper.service.gestureStatus
import kotlinx.coroutines.flow.combine
import dev.lobha.remapper.Picker
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.service.AccessibilityKeeper
import dev.lobha.remapper.service.GestureLifecycle
import dev.lobha.remapper.service.GestureService
import dev.lobha.remapper.service.BackMatrixDisplay
import dev.lobha.remapper.service.KeyAccessibilityService
import dev.lobha.remapper.service.PaymentAppDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RemapperScreen() {
    val context = LocalContext.current
    val state = remember {
        RemapperState(
            config = Config(context),
            syncGestures = { enabled -> GestureLifecycle.apply(context, enabled) },
            updateSensitivityPort = { chop, twist -> GestureService.updateSensitivity(chop, twist) },
            refreshGestureGuardPort = { GestureService.refreshBatteryGuard() },
            refreshSensorsPort = { GestureService.reregisterSensors() },
            accessibilityEnabled = { KeyAccessibilityService.isEnabled(context) },
            capabilitiesReader = { AndroidCapabilitiesProbe.read(context) },
            togglePaymentsPort = { AccessibilityKeeper.toggle(context) },
            previewRearPort = { BackMatrixDisplay.preview(context) },
            detectPaymentAppsPort = { PaymentAppDetector.detect(context) },
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current

    val settings by state.settings.collectAsStateWithLifecycle()
    val actions by state.actions.collectAsStateWithLifecycle()
    val sequences by state.sequences.collectAsStateWithLifecycle()
    val accessibilityOn by state.accessibilityOn.collectAsStateWithLifecycle()
    val learning by state.learning.collectAsStateWithLifecycle()
    val scanCode by state.scanCode.collectAsStateWithLifecycle()
    // RuntimeState lastKey/lastTrigger/recentTriggers are collected inside
    // HeroCard and KeyTestSection, so key events don't recompose the root.
    // Gesture status derives in one place from running/paused/enabled.
    val gestureStatus by combine(
        AppRuntime.instance.gesturesRunning,
        AppRuntime.instance.gesturesPaused,
        state.gesturesEnabled,
    ) { running, paused, enabled -> gestureStatus(running, paused, enabled) }
        .collectAsStateWithLifecycle(initialValue = GestureStatus.OFF)

    val capabilities by state.capabilities.collectAsStateWithLifecycle()
    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    val ioScope = rememberCoroutineScope()
    fun reloadApps() {
        ioScope.launch(Dispatchers.IO) {
            val loaded = loadApps(context)
            withContext(Dispatchers.Main) { apps = loaded }
        }
    }
    LaunchedEffect(Unit) { reloadApps() }
    var watchPickerOpen by remember { mutableStateOf(false) }
    var pendingTrigger by remember { mutableStateOf<Trigger?>(null) }
    var appPickerFor by remember { mutableStateOf<Trigger?>(null) }
    // App list refreshes when a picker that shows it opens, not on every
    // resume (the load itself runs on Dispatchers.IO either way).
    LaunchedEffect(appPickerFor) { if (appPickerFor != null) reloadApps() }
    LaunchedEffect(watchPickerOpen) { if (watchPickerOpen) reloadApps() }
    var practiceOpen by remember { mutableStateOf(false) }
    val mainScrollState = rememberScrollState()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                state.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        if (practiceOpen) {
            GesturePracticeScreen(
                chopSensitivity = settings.chopSensitivity,
                twistSensitivity = settings.twistSensitivity,
                actions = actions,
                onClose = { practiceOpen = false },
                modifier = Modifier.padding(padding),
            )
        } else {
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(mainScrollState)
                .padding(horizontal = 20.dp)
                .padding(top = 10.dp, bottom = 44.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            HeroCard(
                accessibilityOn = accessibilityOn,
                gestureStatus = gestureStatus,
                scanCode = scanCode,
            )

            EssentialKeySection(
                accessibilityOn = accessibilityOn,
                settings = settings,
                setConsumeKey = state::setConsumeKey,
                setCameraShutter = state::setCameraShutter,
                setKeepAccessibility = state::setKeepAccessibility,
                scanCode = scanCode,
                canWriteSettings = capabilities.canWriteSettings,
                actions = actions,
                onTriggerClick = { pendingTrigger = it },
            )
            MotionGesturesSection(
                gestureStatus = gestureStatus,
                settings = settings,
                setGesturesEnabled = state::setGesturesEnabled,
                setChopSensitivity = state::setChopSensitivity,
                setTwistSensitivity = state::setTwistSensitivity,
                actions = actions,
                onTriggerClick = { pendingTrigger = it },
                onPracticeClick = { practiceOpen = true },
                onSliderFinished = state::persistSliders,
            )
            FeelSection(
                settings = settings,
                setHapticStrength = state::setHapticStrength,
                dndAccess = capabilities.dndAccess,
                setRearMatrixDisplay = state::setRearMatrixDisplay,
                setRearScheduleEnabled = state::setRearScheduleEnabled,
                setRearStartMinutes = state::setRearStartMinutes,
                setRearEndMinutes = state::setRearEndMinutes,
                onPreviewRear = state::previewRear,
            )
            WhenLockedSection(
                settings = settings,
                setOnlyWhenUnlocked = state::setOnlyWhenUnlocked,
                setIgnoreGesturesWhenLocked = state::setIgnoreGesturesWhenLocked,
                setIgnoreCameraWhenLocked = state::setIgnoreCameraWhenLocked,
            )
            BatterySection(
                settings = settings,
                setBatteryGuard = state::setBatteryGuard,
                setBatteryGuardPercent = state::setBatteryGuardPercent,
                setBatteryGuardSaver = state::setBatteryGuardSaver,
                onSliderFinished = state::persistSliders,
            )

            PaymentsSection(
                settings = settings,
                setPaymentGuard = state::setPaymentGuard,
                onAutoAddDetected = state::autoAddDetectedPaymentApps,
                removeWatchPackage = state::removeWatchPackage,
                canWriteSettings = capabilities.canWriteSettings,
                usageAccess = capabilities.usageAccess,
                apps = apps,
                accessibilityOn = accessibilityOn,
                onWatchPickerOpen = { watchPickerOpen = true },
                onTogglePayments = state::togglePayments,
            )

            KeyTestSection(
                learning = learning,
                onStartLearning = state::startLearning,
                onKeyLearned = state::onKeyLearned,
            )

            FreeSinglePressSection(packages = capabilities.packages)

            ResetSection(onResetActions = state::resetActions)

            CustomSequencesSection(
                sequences = sequences,
                apps = apps,
                actions = actions,
                onSave = state::upsertSequence,
                onDelete = state::deleteSequence,
                onAppsPickerOpen = { reloadApps() },
            )

            SupportSection(
                onSupportClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://razorpay.me/@lobhasamitpaithankar")),
                        )
                    }
                },
            )
        }
        }
    }

    val triggerForSheet = pendingTrigger
    if (triggerForSheet != null) {
        ActionSheet(
            title = triggerForSheet.label,
            subtitle = triggerForSheet.hint,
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

