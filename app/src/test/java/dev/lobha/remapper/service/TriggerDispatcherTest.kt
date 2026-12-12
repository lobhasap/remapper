package dev.lobha.remapper.service

import dev.lobha.remapper.ActionParams
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerDispatcherTest {

    private class Recorder {
        val published = mutableListOf<TriggerIdentity>()
        val haptics = mutableListOf<Int>()
        val ran = mutableListOf<ActionSpec>()
        val log = mutableListOf<String>()
        var shutterTaps = 0
        var shutterHandled = true

        fun dispatcher() = TriggerDispatcher(
            publish = { identity, _ -> published += identity },
            tickHaptics = { haptics += it },
            runAction = { ran += it },
            tapShutter = {
                shutterTaps++
                shutterHandled
            },
            log = { log += it },
        )
    }

    private fun settings(
        batteryGuard: Boolean = false,
        batteryGuardPercent: Int = 15,
        batteryGuardSaver: Boolean = true,
        onlyWhenUnlocked: Boolean = false,
        ignoreGesturesWhenLocked: Boolean = false,
        ignoreCameraWhenLocked: Boolean = false,
        cameraShutter: Boolean = true,
        hapticStrength: Int = 2,
    ) = Settings.defaults().copy(
        batteryGuard = batteryGuard,
        batteryGuardPercent = batteryGuardPercent,
        batteryGuardSaver = batteryGuardSaver,
        onlyWhenUnlocked = onlyWhenUnlocked,
        ignoreGesturesWhenLocked = ignoreGesturesWhenLocked,
        ignoreCameraWhenLocked = ignoreCameraWhenLocked,
        cameraShutter = cameraShutter,
        hapticStrength = hapticStrength,
        chopSensitivity = 1f,
        twistSensitivity = 1f,
        keepAccessibility = false,
        paymentGuard = false,
        paymentGuardApps = emptySet(),
    )

    private fun dispatch(
        r: Recorder,
        input: TriggerInput = TriggerInput.KEY,
        settings: Settings = settings(),
        spec: ActionSpec = ActionSpec(ActionType.TORCH),
        locked: Boolean = false,
        level: Int = 80,
        saver: Boolean = false,
        cachedGesturePaused: Boolean = false,
    ) = r.dispatcher().dispatch(
        input = input,
        trigger = Trigger.KEY_DOUBLE,
        settings = settings,
        spec = spec,
        locked = locked,
        levelPercent = level,
        saverOn = saver,
        gestureBatteryPaused = cachedGesturePaused,
    )

    @Test
    fun noneActionHasNoSideEffects() {
        val r = Recorder()
        assertFalse(dispatch(r, spec = ActionSpec(ActionType.NONE)))
        assertTrue(r.published.isEmpty() && r.haptics.isEmpty() && r.ran.isEmpty())
    }

    @Test
    fun happyPathTicksRunsThenPublishesInOrder() {
        val r = Recorder()
        val order = mutableListOf<String>()
        var publishContext: PublishContext? = null
        val d = TriggerDispatcher(
            publish = { identity, ctx ->
                publishContext = ctx
                order += "publish:${identity.label}"
            },
            tickHaptics = { order += "tick:$it" },
            runAction = { order += "run:${it.type}" },
            tapShutter = { true },
            log = {},
        )
        assertTrue(
            d.dispatch(
                TriggerInput.GESTURE, Trigger.GESTURE_CHOP, settings(hapticStrength = 3),
                ActionSpec(ActionType.TORCH), locked = false, levelPercent = 80, saverOn = false,
            ),
        )
        assertEquals(listOf("tick:3", "run:TORCH", "publish:Chop chop"), order)
        // Publish consumers (sequence outputs) reuse this same per-event
        // snapshot instead of re-reading settings/battery at publish time.
        assertEquals(
            PublishContext(settings(hapticStrength = 3), locked = false, levelPercent = 80, saverOn = false),
            publishContext,
        )
    }

    @Test
    fun liveBatteryBlocksBothInputsEvenWhenGestureCacheIsStale() {
        val guarded = settings(batteryGuard = true, batteryGuardPercent = 20)
        val keyRec = Recorder()
        assertFalse(dispatch(keyRec, settings = guarded, level = 10))
        assertTrue(keyRec.ran.isEmpty())

        // Regression: the gesture path used to consult only its cached flag,
        // so a threshold raised in the UI kept gestures alive until the next
        // battery broadcast. Live signals must block even with a stale cache.
        val gestureRec = Recorder()
        assertFalse(
            dispatch(
                gestureRec,
                input = TriggerInput.GESTURE,
                settings = guarded,
                level = 10,
                cachedGesturePaused = false,
            ),
        )
        assertTrue(gestureRec.ran.isEmpty())
    }

    @Test
    fun batterySaverBlocksWhenLinkedAndCachedGesturePauseBlocks() {
        val saverRec = Recorder()
        assertFalse(dispatch(saverRec, settings = settings(batteryGuard = true), saver = true))

        val cachedRec = Recorder()
        assertFalse(
            dispatch(
                cachedRec,
                input = TriggerInput.GESTURE,
                settings = settings(batteryGuard = false),
                cachedGesturePaused = true,
            ),
        )
    }

    @Test
    fun lockGuardsAreInputSpecific() {
        val keyLocked = Recorder()
        assertFalse(
            dispatch(keyLocked, settings = settings(onlyWhenUnlocked = true), locked = true),
        )
        val gestureWithKeyGuard = Recorder()
        assertTrue(
            dispatch(
                gestureWithKeyGuard,
                input = TriggerInput.GESTURE,
                settings = settings(onlyWhenUnlocked = true),
                locked = true,
            ),
        )

        val gestureLocked = Recorder()
        assertFalse(
            dispatch(
                gestureLocked,
                input = TriggerInput.GESTURE,
                settings = settings(ignoreGesturesWhenLocked = true),
                locked = true,
            ),
        )
        val keyWithGestureGuard = Recorder()
        assertTrue(
            dispatch(
                keyWithGestureGuard,
                settings = settings(ignoreGesturesWhenLocked = true),
                locked = true,
            ),
        )
    }

    @Test
    fun cameraActionLockBlocksBothInputs() {
        val guarded = settings(ignoreCameraWhenLocked = true)
        val spec = ActionSpec(ActionType.CAMERA)
        assertFalse(dispatch(Recorder(), settings = guarded, spec = spec, locked = true))
        assertFalse(
            dispatch(
                Recorder(),
                input = TriggerInput.GESTURE,
                settings = guarded,
                spec = spec,
                locked = true,
            ),
        )
        assertTrue(dispatch(Recorder(), settings = guarded, spec = spec, locked = false))
    }

    @Test
    fun openAppTargetIsLogged() {
        val r = Recorder()
        val spec = ActionSpec(ActionType.OPEN_APP, ActionParams.App("com.example.bank", "Bank"))
        assertTrue(dispatch(r, spec = spec))
        assertEquals(listOf("trigger Double press -> OPEN_APP (com.example.bank)"), r.log)
    }

    @Test
    fun shutterOwnsKeyOnlyWithModeCameraAndNoKeyLock() {
        val r = Recorder()
        val d = r.dispatcher()
        assertTrue(d.dispatchShutter(settings(), locked = false, cameraInFront = true, downRepeatZero = true))
        assertEquals(1, r.shutterTaps)
        assertEquals(listOf(TriggerIdentity.CameraShutter), r.published)
        assertTrue(r.haptics.isEmpty())
    }

    @Test
    fun shutterTapOnlyOnFreshDownAndPublishesOnlyWhenHandled() {
        val r = Recorder()
        val d = r.dispatcher()
        // ACTION_UP still belongs to the shutter path (key stays owned during
        // a camera session) but must not tap again.
        assertTrue(d.dispatchShutter(settings(), locked = false, cameraInFront = true, downRepeatZero = false))
        assertEquals(0, r.shutterTaps)

        r.shutterHandled = false
        assertTrue(d.dispatchShutter(settings(), locked = false, cameraInFront = true, downRepeatZero = true))
        assertEquals(1, r.shutterTaps)
        assertTrue(r.published.isEmpty())
    }

    @Test
    fun shutterYieldedWhenModeOffLockedOrNoCamera() {
        val r = Recorder()
        val d = r.dispatcher()
        assertFalse(
            d.dispatchShutter(
                settings(cameraShutter = false),
                locked = false, cameraInFront = true, downRepeatZero = true,
            ),
        )
        assertFalse(
            d.dispatchShutter(
                settings(onlyWhenUnlocked = true),
                locked = true, cameraInFront = true, downRepeatZero = true,
            ),
        )
        assertFalse(
            d.dispatchShutter(settings(), locked = false, cameraInFront = false, downRepeatZero = true),
        )
        assertEquals(0, r.shutterTaps)
    }

    // ------------------------------------------------------- shared guard list

    private fun blocked(
        type: ActionType,
        settings: Settings = settings(),
        locked: Boolean = false,
        batteryBlocked: Boolean = false,
        inputLockBlocked: Boolean = false,
    ) = guardBlocked(type, settings, locked, batteryBlocked, inputLockBlocked)

    @Test
    fun guardBlocksNoneAction() {
        assertTrue(blocked(ActionType.NONE))
    }

    @Test
    fun guardBlocksCameraWhenLockedAndGuardOn() {
        val guarded = settings(ignoreCameraWhenLocked = true)
        assertTrue(blocked(ActionType.CAMERA, guarded, locked = true))
        assertFalse(blocked(ActionType.CAMERA, guarded, locked = false))
        assertFalse(blocked(ActionType.CAMERA, settings(), locked = true))
    }

    @Test
    fun guardPassesNonCameraActionsWhenLocked() {
        val guarded = settings(ignoreCameraWhenLocked = true)
        assertFalse(blocked(ActionType.TORCH, guarded, locked = true))
        assertFalse(blocked(ActionType.OPEN_APP, guarded, locked = true))
    }

    @Test
    fun guardBlocksOnBatteryVerdict() {
        val guarded = settings(batteryGuard = true, batteryGuardPercent = 20)
        assertTrue(
            blocked(
                ActionType.TORCH,
                guarded,
                batteryBlocked = BatteryPolicy.paused(guarded, levelPercent = 10, saverOn = false),
            ),
        )
        assertFalse(
            blocked(
                ActionType.TORCH,
                guarded,
                batteryBlocked = BatteryPolicy.paused(guarded, levelPercent = 80, saverOn = false),
            ),
        )
    }

    @Test
    fun guardBlocksOnInputLockVerdict() {
        assertTrue(blocked(ActionType.TORCH, inputLockBlocked = true))
    }
}
