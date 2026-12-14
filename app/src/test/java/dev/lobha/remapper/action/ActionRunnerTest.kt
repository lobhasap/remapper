package dev.lobha.remapper.action

import android.content.ContextWrapper
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionRunnerTest {

    private class FakeKeyActions(
        var globalResult: Boolean = true,
        var captureResult: Boolean = true,
        var shutterResult: Boolean = true,
        var cameraInFrontResult: Boolean = true,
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

        override fun isCameraInFront(): Boolean = cameraInFrontResult
    }

    // Never dereferenced by the actions under test.
    private val context = ContextWrapper(null)

    @Test
    fun navigationGoesThroughTheInterface() {
        val actions = FakeKeyActions()

        ActionRunner.run(context, actions, ActionSpec(ActionType.HOME), locked = false)
        ActionRunner.run(context, actions, ActionSpec(ActionType.BACK), locked = false)
        ActionRunner.run(context, actions, ActionSpec(ActionType.RECENTS), locked = false)
        ActionRunner.run(context, actions, ActionSpec(ActionType.LOCK_SCREEN), locked = false)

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

        ActionRunner.run(context, actions, ActionSpec(ActionType.SCREENSHOT), locked = false)

        assertEquals(listOf(GlobalAction.SCREENSHOT), actions.globals)
        assertEquals(0, actions.captures)
    }

    @Test
    fun screenshotFallsBackToCapture() {
        val actions = FakeKeyActions(globalResult = false)

        ActionRunner.run(context, actions, ActionSpec(ActionType.SCREENSHOT), locked = false)

        assertEquals(1, actions.captures)
    }

    @Test
    fun shutterGoesThroughTheInterface() {
        val actions = FakeKeyActions()

        ActionRunner.run(context, actions, ActionSpec(ActionType.CAMERA_SHUTTER), locked = false)

        assertEquals(1, actions.shutters)
    }

    @Test
    fun shutterRequiresCameraInFront() {
        val actions = FakeKeyActions(cameraInFrontResult = false)
        val port = FakePort()

        ActionRunner.run(port, actions, ActionSpec(ActionType.CAMERA_SHUTTER), locked = false)

        assertEquals(0, actions.shutters)
        assertEquals(listOf("Open a camera app first"), port.toasts)
    }

    @Test
    fun doingNothingTouchesNothing() {
        val actions = FakeKeyActions()

        ActionRunner.run(context, actions, ActionSpec(ActionType.NONE), locked = false)

        assertEquals(emptyList<GlobalAction>(), actions.globals)
        assertEquals(0, actions.captures)
        assertEquals(0, actions.shutters)
    }

    // ------------------------------------------------------------ system port seam

    private class FakePort : SystemActionPort {
        var flash = true
        var torchOn = false
        val torchSets = mutableListOf<Boolean>()
        var cameraOpened = false
        var cameraOpenedLocked: Boolean? = null
        val mediaKeys = mutableListOf<Int>()
        var ringer = 2 // AudioManager.RINGER_MODE_NORMAL
        val ringerSets = mutableListOf<Int>()
        var silentAllowed = true
        var launchable = true
        val launched = mutableListOf<String>()
        val toasts = mutableListOf<String>()

        override fun toast(message: String) {
            toasts += message
        }

        override fun hasFlash(): Boolean = flash

        override fun isTorchOn(): Boolean = torchOn

        override fun setTorch(on: Boolean) {
            torchSets += on
            torchOn = on
        }

        override fun openCamera(locked: Boolean) {
            cameraOpened = true
            cameraOpenedLocked = locked
        }

        override fun dispatchMediaKey(keyCode: Int) {
            mediaKeys += keyCode
        }

        override fun ringerMode(): Int = ringer

        override fun setRingerMode(mode: Int) {
            ringerSets += mode
            ringer = mode
        }

        override fun canSilent(): Boolean = silentAllowed

        override fun hasLaunchIntent(packageName: String): Boolean = launchable

        override fun startApp(packageName: String) {
            launched += packageName
        }
    }

    @Test
    fun torchTogglesThroughThePort() {
        val port = FakePort()

        ActionRunner.run(port, null, ActionSpec(ActionType.TORCH), locked = false)
        ActionRunner.run(port, null, ActionSpec(ActionType.TORCH), locked = false)

        assertEquals(listOf(true, false), port.torchSets)
    }

    @Test
    fun torchWithoutFlashToastsAndDoesNotSet() {
        val port = FakePort().apply { flash = false }

        ActionRunner.run(port, null, ActionSpec(ActionType.TORCH), locked = false)

        assertEquals(listOf("This device has no flash"), port.toasts)
        assertTrue(port.torchSets.isEmpty())
    }

    @Test
    fun ringerCycleHonoursSilentAccess() {
        val port = FakePort().apply { silentAllowed = true; ringer = 2 }

        ActionRunner.run(port, null, ActionSpec(ActionType.RINGER_CYCLE), locked = false)
        ActionRunner.run(port, null, ActionSpec(ActionType.RINGER_CYCLE), locked = false)
        ActionRunner.run(port, null, ActionSpec(ActionType.RINGER_CYCLE), locked = false)

        assertEquals(listOf(1, 0, 2), port.ringerSets)
    }

    @Test
    fun ringerCycleWithoutSilentAccessSkipsSilentAndCoercesUnknown() {
        val port = FakePort().apply { silentAllowed = false; ringer = 1 }

        ActionRunner.run(port, null, ActionSpec(ActionType.RINGER_CYCLE), locked = false)
        assertEquals(listOf(2), port.ringerSets)

        // Unknown current mode (e.g. 99) coerces to the head of the cycle.
        port.ringer = 99
        ActionRunner.run(port, null, ActionSpec(ActionType.RINGER_CYCLE), locked = false)
        assertEquals(listOf(2, 2), port.ringerSets)
    }

    @Test
    fun nextRingerModeIsPure() {
        assertEquals(1, ActionRunner.nextRingerMode(2, canSilent = true))
        assertEquals(0, ActionRunner.nextRingerMode(1, canSilent = true))
        assertEquals(2, ActionRunner.nextRingerMode(0, canSilent = true))
        assertEquals(2, ActionRunner.nextRingerMode(1, canSilent = false))
        assertEquals(2, ActionRunner.nextRingerMode(99, canSilent = false))
    }

    @Test
    fun mediaKeysAndCameraGoThroughThePort() {
        val port = FakePort()

        ActionRunner.run(port, null, ActionSpec(ActionType.PLAY_PAUSE), locked = false)
        ActionRunner.run(port, null, ActionSpec(ActionType.NEXT_TRACK), locked = false)
        ActionRunner.run(port, null, ActionSpec(ActionType.PREV_TRACK), locked = false)
        ActionRunner.run(port, null, ActionSpec(ActionType.CAMERA), locked = true)

        assertEquals(3, port.mediaKeys.size)
        assertTrue(port.cameraOpened)
        // The locked verdict from the dispatch snapshot reaches the port
        // (it selects the secure camera intent) - no fresh read.
        assertEquals(true, port.cameraOpenedLocked)
    }

    @Test
    fun openAppValidatesBeforeLaunching() {
        val port = FakePort()

        ActionRunner.run(port, null, ActionSpec(ActionType.OPEN_APP), locked = false)
        assertEquals(listOf("No app chosen yet"), port.toasts)

        port.launchable = false
        ActionRunner.run(
            port, null,
            ActionSpec(ActionType.OPEN_APP, dev.lobha.remapper.ActionParams.App("com.gone", "Gone")),
            locked = false,
        )
        assertEquals("That app is not installed any more", port.toasts.last())

        port.launchable = true
        ActionRunner.run(
            port, null,
            ActionSpec(ActionType.OPEN_APP, dev.lobha.remapper.ActionParams.App("com.example", "Example")),
            locked = false,
        )
        assertEquals(listOf("com.example"), port.launched)
    }

    @Test
    fun accessibilityActionsToastThroughThePortWhenUnavailable() {
        val port = FakePort()

        ActionRunner.run(port, null, ActionSpec(ActionType.HOME), locked = false)
        ActionRunner.run(port, null, ActionSpec(ActionType.CAMERA_SHUTTER), locked = false)
        ActionRunner.run(port, null, ActionSpec(ActionType.SCREENSHOT), locked = false)

        assertEquals(
            listOf(
                "Enable the accessibility service first",
                "Enable the accessibility service first",
                "Enable the accessibility service first",
            ),
            port.toasts,
        )
    }

    @Test
    fun screenshotFailureToastsThroughThePort() {
        val port = FakePort()
        val actions = FakeKeyActions(globalResult = false, captureResult = false)

        ActionRunner.run(port, actions, ActionSpec(ActionType.SCREENSHOT), locked = false)

        assertEquals(listOf("Screenshot failed"), port.toasts)
    }
}
