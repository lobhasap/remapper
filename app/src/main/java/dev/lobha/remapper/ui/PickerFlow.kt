package dev.lobha.remapper.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.lobha.remapper.ActionParams
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Picker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One step of the action→optional-app picker chain. Screen and section
 * supply only a target [T], a title/subtitle, and the current value;
 * the chain rules (which action types detour to the app sheet, how an
 * app pick becomes an OPEN_APP spec, dismissals commit nothing) live
 * in [PickerFlow] exactly once. Previously the flow was copy-pasted in
 * the screen (trigger mapping) and the sequences section (sequence
 * output), with the app-list reload triggered from four separate
 * sites across both.
 */
internal sealed interface PickerStep<out T> {
    data object Idle : PickerStep<Nothing>

    data class ChoosingAction<T>(
        val target: T,
        val title: String,
        val subtitle: String,
        val current: ActionSpec,
    ) : PickerStep<T>

    data class ChoosingApp<T>(val target: T) : PickerStep<T>
}

/**
 * The picker-flow state machine, generic over the commit target: the
 * screen commits per-trigger specs, the sequence builder commits to
 * its draft. [onCommit] is a settable port (wired during composition)
 * so the remembered flow always routes to the current target owner.
 */
internal class PickerFlow<T> {

    var step: PickerStep<T> by mutableStateOf(PickerStep.Idle)
        private set

    var onCommit: (target: T, spec: ActionSpec) -> Unit = { _, _ -> }

    fun openAction(target: T, title: String, subtitle: String, current: ActionSpec) {
        step = PickerStep.ChoosingAction(target, title, subtitle, current)
    }

    fun pickActionType(type: ActionType) {
        val current = step as? PickerStep.ChoosingAction<T> ?: return
        if (type.picker == Picker.APP) {
            step = PickerStep.ChoosingApp(current.target)
        } else {
            onCommit(current.target, ActionSpec(type))
            step = PickerStep.Idle
        }
    }

    fun pickApp(app: AppEntry) {
        val current = step as? PickerStep.ChoosingApp<T> ?: return
        onCommit(
            current.target,
            ActionSpec(ActionType.OPEN_APP, ActionParams.App(app.pkg, app.label)),
        )
        step = PickerStep.Idle
    }

    fun dismiss() {
        step = PickerStep.Idle
    }
}

/**
 * Renders whichever sheet the flow is on, and fires [onAppSheetOpen]
 * when the app sheet opens (the app-list reload trigger — the list
 * refreshes when a picker that shows it opens, not on every resume).
 */
@Composable
internal fun PickerFlowSheets(
    flow: PickerFlow<*>,
    apps: List<AppEntry>,
    onAppSheetOpen: () -> Unit = {},
) {
    when (val step = flow.step) {
        is PickerStep.ChoosingAction -> ActionSheet(
            title = step.title,
            subtitle = step.subtitle,
            current = step.current,
            onDismiss = flow::dismiss,
            onPick = flow::pickActionType,
        )

        is PickerStep.ChoosingApp -> {
            LaunchedEffect(step) { onAppSheetOpen() }
            AppSheet(
                apps = apps,
                onDismiss = flow::dismiss,
                onPick = flow::pickApp,
            )
        }

        PickerStep.Idle -> Unit
    }
}

/**
 * The installed-apps list behind every app picker: loaded once (on IO)
 * and reloaded on demand via [reload] — the single reload trigger the
 * picker flows and the watch-app picker share, instead of four
 * separate call sites each launching its own load.
 */
internal class AppList(private val load: ((List<AppEntry>) -> Unit) -> Unit) {

    var apps: List<AppEntry> by mutableStateOf(emptyList())
        private set

    fun reload() = load { apps = it }
}

@Composable
internal fun rememberAppList(): AppList {
    val context: Context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list = remember {
        AppList { onLoaded ->
            scope.launch(Dispatchers.IO) {
                val loaded = loadApps(context)
                withContext(Dispatchers.Main) { onLoaded(loaded) }
            }
        }
    }
    LaunchedEffect(Unit) { list.reload() }
    return list
}
