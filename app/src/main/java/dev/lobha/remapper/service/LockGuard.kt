package dev.lobha.remapper.service

import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Settings

/**
 * The lock-screen policy, kept free of Android types so it is unit-tested:
 * the key, motion gestures and the "Open camera" action each have their own guard.
 */
object LockGuard {

    /** The Essential Key does nothing while the lock screen is up. */
    fun blocksKey(settings: Settings, locked: Boolean): Boolean =
        locked && settings.onlyWhenUnlocked

    /** Chop, twist and flip do nothing while the lock screen is up. */
    fun blocksGesture(settings: Settings, locked: Boolean): Boolean =
        locked && settings.ignoreGesturesWhenLocked

    /**
     * "Open camera" does nothing while locked. Only the explicit camera action is
     * guarded; the in-app shutter (camera already in front) is a separate feature.
     */
    fun blocksAction(settings: Settings, type: ActionType, locked: Boolean): Boolean =
        locked && settings.ignoreCameraWhenLocked && type == ActionType.CAMERA
}
