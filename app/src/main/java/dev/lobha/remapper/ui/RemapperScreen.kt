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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberCoroutineScope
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
import dev.lobha.remapper.service.BackMatrixDisplay
import dev.lobha.remapper.service.BatteryPolicy
import dev.lobha.remapper.service.ForegroundPackage
import dev.lobha.remapper.service.KeyAccessibilityService
import dev.lobha.remapper.service.PaymentAppDetector
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun RemapperScreen() {
    val context = LocalContext.current
    val state = remember {
        RemapperState(
            store = ConfigSettingsStore(Config(context)),
            gestures = AndroidGestureControl(context),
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
    val gesturesRunning by state.gesturesRunning.collectAsStateWithLifecycle()
    val gesturesPaused by Events.gesturesPaused.collectAsStateWithLifecycle()
    val learning by state.learning.collectAsStateWithLifecycle()
    val scanCode by state.scanCode.collectAsStateWithLifecycle()
    val lastTrigger by Events.lastTrigger.collectAsStateWithLifecycle()
    val recentTriggers by Events.recentTriggers.collectAsStateWithLifecycle()
    val lastKey by Events.lastKey.collectAsStateWithLifecycle()

    val capabilities by state.capabilities.collectAsStateWithLifecycle()

    // While learning, the service persists the captured key directly; mirror
    // it live so the panel stops saying "Listening…" without a resume.
    LaunchedEffect(lastKey) {
        val key = lastKey
        if (learning && key != null) state.onKeyLearned(key.scanCode)
    }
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
    var practiceOpen by remember { mutableStateOf(false) }
    val mainScrollState = rememberScrollState()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                state.refresh()
                reloadApps()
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
                gesturesRunning = gesturesRunning,
                gesturesPaused = gesturesPaused,
                gesturesEnabled = settings.gesturesEnabled,
                latestEvent = recentTriggers.firstOrNull(),
                recentTriggers = recentTriggers,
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
                gesturesRunning = gesturesRunning,
                gesturesPaused = gesturesPaused,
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
                lastKey = lastKey,
                lastTrigger = lastTrigger,
                onStartLearning = state::startLearning,
            )

            FreeSinglePressSection(packages = capabilities.packages)

            ResetSection(onResetActions = state::resetActions)

            CustomSequencesSection(
                sequences = sequences,
                apps = apps,
                actions = actions,
                onSave = state::upsertSequence,
                onDelete = state::deleteSequence,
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

