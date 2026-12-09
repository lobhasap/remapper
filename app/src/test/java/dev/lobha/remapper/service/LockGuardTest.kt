package dev.lobha.remapper.service

import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Settings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockGuardTest {

    private fun settings(
        onlyWhenUnlocked: Boolean = false,
        ignoreGesturesWhenLocked: Boolean = false,
        ignoreCameraWhenLocked: Boolean = false,
    ) = Settings(
        consumeKey = true,
        cameraShutter = true,
        gesturesEnabled = true,
        onlyWhenUnlocked = onlyWhenUnlocked,
        ignoreGesturesWhenLocked = ignoreGesturesWhenLocked,
        ignoreCameraWhenLocked = ignoreCameraWhenLocked,
        batteryGuard = false,
        batteryGuardPercent = 15,
        batteryGuardSaver = true,
        hapticStrength = 2,
        chopSensitivity = 1f,
        twistSensitivity = 1f,
        keepAccessibility = false,
        paymentGuard = false,
        paymentGuardApps = emptySet(),
    )

    @Test
    fun keyGuardBlocksOnlyWhileLockedAndEnabled() {
        assertTrue(LockGuard.blocksKey(settings(onlyWhenUnlocked = true), locked = true))
        assertFalse(LockGuard.blocksKey(settings(onlyWhenUnlocked = true), locked = false))
        assertFalse(LockGuard.blocksKey(settings(onlyWhenUnlocked = false), locked = true))
    }

    @Test
    fun gestureGuardIsIndependentOfTheKeyGuard() {
        assertTrue(LockGuard.blocksGesture(settings(ignoreGesturesWhenLocked = true), locked = true))
        assertFalse(LockGuard.blocksGesture(settings(ignoreGesturesWhenLocked = true), locked = false))
        assertFalse(LockGuard.blocksGesture(settings(ignoreGesturesWhenLocked = false), locked = true))

        // The key guard does not silence gestures, and the gesture guard does not silence the key.
        assertFalse(LockGuard.blocksGesture(settings(onlyWhenUnlocked = true), locked = true))
        assertFalse(LockGuard.blocksKey(settings(ignoreGesturesWhenLocked = true), locked = true))
    }

    @Test
    fun cameraGuardBlocksOnlyTheCameraActionWhileLocked() {
        val guard = settings(ignoreCameraWhenLocked = true)

        assertTrue(LockGuard.blocksAction(guard, ActionType.CAMERA, locked = true))
        assertFalse(LockGuard.blocksAction(guard, ActionType.CAMERA, locked = false))
        assertFalse(LockGuard.blocksAction(settings(), ActionType.CAMERA, locked = true))
    }

    @Test
    fun cameraGuardLeavesOtherActionsAlone() {
        val guard = settings(ignoreCameraWhenLocked = true)

        assertFalse(LockGuard.blocksAction(guard, ActionType.TORCH, locked = true))
        // The in-app shutter is a separate feature from the "Open camera" action.
        assertFalse(LockGuard.blocksAction(guard, ActionType.CAMERA_SHUTTER, locked = true))
        // Opening a chosen app is not the camera action.
        assertFalse(LockGuard.blocksAction(guard, ActionType.OPEN_APP, locked = true))
    }
}
