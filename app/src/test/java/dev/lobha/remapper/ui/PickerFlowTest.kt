package dev.lobha.remapper.ui

import dev.lobha.remapper.ActionParams
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerFlowTest {

    private class Harness {
        val commits = mutableListOf<Pair<Trigger, ActionSpec>>()
        val flow = PickerFlow<Trigger>().apply {
            onCommit = { target, spec -> commits += target to spec }
        }
    }

    private fun open(h: Harness, trigger: Trigger = Trigger.KEY_SINGLE) {
        h.flow.openAction(trigger, trigger.label, trigger.hint, ActionSpec(ActionType.TORCH))
    }

    @Test
    fun openShowsActionStepWithTargetAndCurrent() {
        val h = Harness()
        open(h)

        val step = h.flow.step as PickerStep.ChoosingAction
        assertEquals(Trigger.KEY_SINGLE, step.target)
        assertEquals("Single press", step.title)
        assertEquals(ActionType.TORCH, step.current.type)
        assertTrue(h.commits.isEmpty())
    }

    @Test
    fun plainTypePickCommitsSpecAndCloses() {
        val h = Harness()
        open(h)

        h.flow.pickActionType(ActionType.CAMERA)

        assertEquals(
            listOf(Trigger.KEY_SINGLE to ActionSpec(ActionType.CAMERA)),
            h.commits,
        )
        assertEquals(PickerStep.Idle, h.flow.step)
    }

    @Test
    fun appTypePickChainsToAppStepWithoutCommitting() {
        val h = Harness()
        open(h)

        h.flow.pickActionType(ActionType.OPEN_APP)

        assertTrue(h.commits.isEmpty())
        assertEquals(PickerStep.ChoosingApp(Trigger.KEY_SINGLE), h.flow.step)
    }

    @Test
    fun appPickCommitsOpenAppSpecAndCloses() {
        val h = Harness()
        open(h, Trigger.GESTURE_CHOP)
        h.flow.pickActionType(ActionType.OPEN_APP)

        h.flow.pickApp(AppEntry(label = "Bank", pkg = "com.example.bank"))

        assertEquals(
            listOf(
                Trigger.GESTURE_CHOP to ActionSpec(
                    ActionType.OPEN_APP,
                    ActionParams.App("com.example.bank", "Bank"),
                ),
            ),
            h.commits,
        )
        assertEquals(PickerStep.Idle, h.flow.step)
    }

    @Test
    fun dismissCommitsNothingFromEitherStep() {
        val h = Harness()
        open(h)
        h.flow.dismiss()
        assertEquals(PickerStep.Idle, h.flow.step)

        open(h)
        h.flow.pickActionType(ActionType.OPEN_APP)
        h.flow.dismiss()

        assertEquals(PickerStep.Idle, h.flow.step)
        assertTrue(h.commits.isEmpty())
    }

    @Test
    fun picksWhileIdleAreNoOps() {
        val h = Harness()

        h.flow.pickActionType(ActionType.TORCH)
        h.flow.pickApp(AppEntry(label = "Bank", pkg = "com.example.bank"))

        assertEquals(PickerStep.Idle, h.flow.step)
        assertTrue(h.commits.isEmpty())
    }

    @Test
    fun reopeningReplacesTarget() {
        val h = Harness()
        open(h, Trigger.KEY_SINGLE)
        h.flow.pickActionType(ActionType.OPEN_APP)

        open(h, Trigger.KEY_DOUBLE)
        h.flow.pickActionType(ActionType.HOME)

        assertEquals(
            listOf(Trigger.KEY_DOUBLE to ActionSpec(ActionType.HOME)),
            h.commits,
        )
        assertEquals(PickerStep.Idle, h.flow.step)
    }

    @Test
    fun appListReloadReplacesAppsFromLoader() {
        var loaded: List<AppEntry> = listOf(AppEntry("Bank", "com.bank"))
        val list = AppList { onLoaded -> onLoaded(loaded) }

        assertTrue(list.apps.isEmpty())
        list.reload()
        assertEquals(loaded, list.apps)

        loaded = listOf(AppEntry("New", "com.new"))
        list.reload()
        assertEquals(loaded, list.apps)
    }
}
