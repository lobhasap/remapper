package dev.lobha.remapper.action

import android.content.ContextWrapper
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import org.junit.Assert.assertEquals
import org.junit.Test

class ActionRunnerTest {

    private class FakeKeyActions(
        var globalResult: Boolean = true,
        var captureResult: Boolean = true,
        var shutterResult: Boolean = true,
    ) : KeyActions {
        val globals = mutableListOf<GlobalAction>()
        var captures = 0
        var shutters = 0

        override fun global(action: GlobalAction): Boolean {
            globals += action
            return globalResult
        }

        override fun captureScreen(): Boolean {
            captures++
            return captureResult
        }

        override fun tapShutter(): Boolean {
            shutters++
            return shutterResult
        }
    }

    // Never dereferenced by the actions under test.
    private val context = ContextWrapper(null)

    @Test
    fun navigationGoesThroughTheInterface() {
        val actions = FakeKeyActions()

        ActionRunner.run(context, actions, ActionSpec(ActionType.HOME))
        ActionRunner.run(context, actions, ActionSpec(ActionType.BACK))
        ActionRunner.run(context, actions, ActionSpec(ActionType.RECENTS))
        ActionRunner.run(context, actions, ActionSpec(ActionType.LOCK_SCREEN))

        assertEquals(
            listOf(
                GlobalAction.HOME,
                GlobalAction.BACK,
                GlobalAction.RECENTS,
                GlobalAction.LOCK_SCREEN,
            ),
            actions.globals,
        )
    }

    @Test
    fun screenshotPrefersTheSystemFlow() {
        val actions = FakeKeyActions(globalResult = true)

        ActionRunner.run(context, actions, ActionSpec(ActionType.SCREENSHOT))

        assertEquals(listOf(GlobalAction.SCREENSHOT), actions.globals)
        assertEquals(0, actions.captures)
    }

    @Test
    fun screenshotFallsBackToCapture() {
        val actions = FakeKeyActions(globalResult = false)

        ActionRunner.run(context, actions, ActionSpec(ActionType.SCREENSHOT))

        assertEquals(1, actions.captures)
    }

    @Test
    fun shutterGoesThroughTheInterface() {
        val actions = FakeKeyActions()

        ActionRunner.run(context, actions, ActionSpec(ActionType.CAMERA_SHUTTER))

        assertEquals(1, actions.shutters)
    }

    @Test
    fun doingNothingTouchesNothing() {
        val actions = FakeKeyActions()

        ActionRunner.run(context, actions, ActionSpec(ActionType.NONE))

        assertEquals(emptyList<GlobalAction>(), actions.globals)
        assertEquals(0, actions.captures)
        assertEquals(0, actions.shutters)
    }
}
