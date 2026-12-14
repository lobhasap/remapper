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

class TriggerRuntimeTest {

    private class Recorder {
        val events = mutableListOf<String>()
        val published = mutableListOf<TriggerIdentity>()
        val log = mutableListOf<String>()
        var lastGuardSignals: GuardSignals? = null
        var shutterTaps = 0
        var shutterHandled = true

        fun runtime(
            signals: () -> GuardSignals = {
                GuardSignals(Settings.defaults(), locked = false, levelPercent = 100, saverOn = false)
            },
            readAction: (Trigger) -> ActionSpec = { ActionSpec(ActionType.TORCH) },
            tapShutter: () -> Boolean = { false },
        ) = TriggerRuntime(
            readSignals = signals,
            readAction = readAction,
            publish = { identity, ctx ->
                published += identity
                lastGuardSignals = ctx
                events += "publish"
            },
            tickHaptics = { events += "haptics:$it" },
            runAction = { spec, _ -> events += "run:${spec.type}" },
            tapShutter = tapShutter,
            log = { log += it },
        )

        /** Runtime whose signal/action reads always report the given firing inputs. */
        fun runtimeFor(
            settings: Settings,
            spec: ActionSpec = ActionSpec(ActionType.TORCH),
            locked: Boolean = false,
            level: Int = 80,
            saver: Boolean = false,
        ) = runtime(
            signals = { GuardSignals(settings, locked, level, saver) },
            readAction = { spec },
            tapShutter = {
                shutterTaps++
                shutterHandled
            },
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

    private fun fire(
        r: Recorder,
        input: TriggerInput = TriggerInput.KEY,
        settings: Settings = settings(),
        spec: ActionSpec = ActionSpec(ActionType.TORCH),
        locked: Boolean = false,
        level: Int = 80,
        saver: Boolean = false,
        cachedGesturePaused: Boolean = false,
    ) = r.runtimeFor(settings, spec, locked, level, saver)
        .fire(input, Trigger.KEY_DOUBLE, gestureBatteryPaused = cachedGesturePaused)

    // ------------------------------------------------------------ assembly

    @Test
    fun fireAssemblesEnvironmentAndRunsBeforePublishing() {
        val rec = Recorder()
        val runtime = rec.runtime()

        val ran = runtime.fire(TriggerInput.KEY, Trigger.KEY_SINGLE)

        assertTrue(ran)
        assertEquals(listOf(TriggerIdentity.Fired(Trigger.KEY_SINGLE)), rec.published)
        assertEquals(listOf("haptics:2", "run:TORCH", "publish"), rec.events)
    }

    @Test
    fun actionIsReadPerFireNotCachedAtConstruction() {
        val rec = Recorder()
        var next = ActionSpec(ActionType.TORCH)
        val runtime = rec.runtime(readAction = { next })

        runtime.fire(TriggerInput.KEY, Trigger.KEY_SINGLE)
        next = ActionSpec(ActionType.CAMERA)
        runtime.fire(TriggerInput.KEY, Trigger.KEY_SINGLE)

        assertEquals(listOf("haptics:2", "run:TORCH", "publish", "haptics:2", "run:CAMERA", "publish"), rec.events)
    }

    @Test
    fun downTimeSnapshotGovernsFiringOverFreshEnvironment() {
        val rec = Recorder()
        val guarded = settings(batteryGuard = true, batteryGuardPercent = 20)
        // Fresh signals at resolution time are battery-blocked...
        val runtime = rec.runtime(signals = { GuardSignals(guarded, false, 5, false) })
        // ...but the press's down-time snapshot was healthy.
        val snapshot = GuardSignals(settings = guarded, locked = false, levelPercent = 80, saverOn = false)

        assertTrue(runtime.fire(TriggerInput.KEY, Trigger.KEY_SINGLE, snapshot = snapshot))
        assertEquals(listOf("haptics:2", "run:TORCH", "publish"), rec.events)
        // Publish consumers reuse the down-time snapshot verbatim.
        assertEquals(snapshot, rec.lastGuardSignals)
    }

    @Test
    fun downTimeSnapshotBlocksEvenWhenEnvironmentRecovers() {
        val rec = Recorder()
        // Fresh signals are healthy now...
        val runtime = rec.runtime()
        // ...but at DOWN the battery guard was engaged.
        val guarded = settings(batteryGuard = true, batteryGuardPercent = 20)
        val snapshot = GuardSignals(settings = guarded, locked = false, levelPercent = 5, saverOn = false)

        assertFalse(runtime.fire(TriggerInput.KEY, Trigger.KEY_SINGLE, snapshot = snapshot))
        assertTrue(rec.events.isEmpty())
        assertTrue(rec.published.isEmpty())
    }

    @Test
    fun suppliedSnapshotSkipsSignalReadEntirely() {
        val rec = Recorder()
        var reads = 0
        val runtime = rec.runtime(signals = {
            reads++
            GuardSignals(Settings.defaults(), locked = false, levelPercent = 100, saverOn = false)
        })
        val snapshot = GuardSignals(Settings.defaults(), locked = false, levelPercent = 100, saverOn = false)

        // With a down-time snapshot the reader is never consulted:
        // no fresh read is taken only to be discarded.
        assertTrue(runtime.fire(TriggerInput.KEY, Trigger.KEY_SINGLE, snapshot = snapshot))
        assertEquals(0, reads)

        assertTrue(runtime.fire(TriggerInput.KEY, Trigger.KEY_SINGLE))
        assertEquals(1, reads)
    }

    // ------------------------------------------------------------ guards

    @Test
    fun noneActionHasNoSideEffects() {
        val r = Recorder()
        assertFalse(fire(r, spec = ActionSpec(ActionType.NONE)))
        assertTrue(r.published.isEmpty() && r.events.isEmpty())
    }

    @Test
    fun happyPathTicksRunsThenPublishesInOrder() {
        val r = Recorder()
        val runtime = r.runtimeFor(settings(hapticStrength = 3))
        assertTrue(runtime.fire(TriggerInput.GESTURE, Trigger.GESTURE_CHOP))
        assertEquals(listOf("haptics:3", "run:TORCH", "publish"), r.events)
        // Publish consumers (sequence outputs) reuse this same per-event
        // snapshot instead of re-reading settings/battery at publish time.
        assertEquals(
            GuardSignals(settings(hapticStrength = 3), locked = false, levelPercent = 80, saverOn = false),
            r.lastGuardSignals,
        )
    }

    @Test
    fun fireBlockedByBatteryPublishesNothing() {
        val rec = Recorder()
        val runtime = rec.runtimeFor(
            settings = settings(batteryGuard = true, batteryGuardPercent = 20),
            level = 5,
        )

        assertFalse(runtime.fire(TriggerInput.KEY, Trigger.KEY_DOUBLE))
        assertTrue(rec.events.isEmpty())
        assertTrue(rec.published.isEmpty())
    }

    @Test
    fun liveBatteryBlocksBothInputsEvenWhenGestureCacheIsStale() {
        val guarded = settings(batteryGuard = true, batteryGuardPercent = 20)
        val keyRec = Recorder()
        assertFalse(fire(keyRec, settings = guarded, level = 10))
        assertTrue(keyRec.events.isEmpty())

        // Regression: the gesture path used to consult only its cached flag,
        // so a threshold raised in the UI kept gestures alive until the next
        // battery broadcast. Live signals must block even with a stale cache.
        val gestureRec = Recorder()
        assertFalse(
            fire(
                gestureRec,
                input = TriggerInput.GESTURE,
                settings = guarded,
                level = 10,
                cachedGesturePaused = false,
            ),
        )
        assertTrue(gestureRec.events.isEmpty())
    }

    @Test
    fun batterySaverBlocksWhenLinkedAndCachedGesturePauseBlocks() {
        val saverRec = Recorder()
        assertFalse(fire(saverRec, settings = settings(batteryGuard = true), saver = true))

        val cachedRec = Recorder()
        assertFalse(
            fire(
                cachedRec,
                input = TriggerInput.GESTURE,
                settings = settings(batteryGuard = false),
                cachedGesturePaused = true,
            ),
        )
    }

    @Test
    fun gestureCachedPauseBlocksDespiteHealthyLiveSignals() {
        val rec = Recorder()
        val runtime = rec.runtimeFor(
            settings = settings(batteryGuard = true, batteryGuardPercent = 20),
            level = 100,
        )

        assertFalse(
            runtime.fire(TriggerInput.GESTURE, Trigger.GESTURE_CHOP, gestureBatteryPaused = true),
        )
        assertTrue(rec.events.isEmpty())
    }

    @Test
    fun lockGuardsAreInputSpecific() {
        val keyLocked = Recorder()
        assertFalse(
            fire(keyLocked, settings = settings(onlyWhenUnlocked = true), locked = true),
        )
        val gestureWithKeyGuard = Recorder()
        assertTrue(
            fire(
                gestureWithKeyGuard,
                input = TriggerInput.GESTURE,
                settings = settings(onlyWhenUnlocked = true),
                locked = true,
            ),
        )

        val gestureLocked = Recorder()
        assertFalse(
            fire(
                gestureLocked,
                input = TriggerInput.GESTURE,
                settings = settings(ignoreGesturesWhenLocked = true),
                locked = true,
            ),
        )
        val keyWithGestureGuard = Recorder()
        assertTrue(
            fire(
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
        assertFalse(fire(Recorder(), settings = guarded, spec = spec, locked = true))
        assertFalse(
            fire(
                Recorder(),
                input = TriggerInput.GESTURE,
                settings = guarded,
                spec = spec,
                locked = true,
            ),
        )
        assertTrue(fire(Recorder(), settings = guarded, spec = spec, locked = false))
    }

    @Test
    fun openAppTargetIsLogged() {
        val r = Recorder()
        val spec = ActionSpec(ActionType.OPEN_APP, ActionParams.App("com.example.bank", "Bank"))
        assertTrue(fire(r, spec = spec))
        assertEquals(listOf("trigger Double press -> OPEN_APP (com.example.bank)"), r.log)
    }

    // ------------------------------------------------------------ shutter

    @Test
    fun shutterDelegatesAndPublishesOnlyWhenTapLands() {
        val recOk = Recorder()
        val runtimeOk = recOk.runtime(tapShutter = { true })
        assertTrue(
            runtimeOk.dispatchShutter(
                settings = Settings.defaults(),
                locked = false,
                cameraInFront = true,
                downRepeatZero = true,
            ),
        )
        assertEquals(listOf(TriggerIdentity.CameraShutter), recOk.published)

        val recFail = Recorder()
        val runtimeFail = recFail.runtime(tapShutter = { false })
        assertTrue(
            runtimeFail.dispatchShutter(
                settings = Settings.defaults(),
                locked = false,
                cameraInFront = true,
                downRepeatZero = true,
            ),
        )
        assertTrue(recFail.published.isEmpty())
    }

    @Test
    fun shutterOwnsKeyOnlyWithModeCameraAndNoKeyLock() {
        val r = Recorder()
        val runtime = r.runtimeFor(settings())
        assertTrue(runtime.dispatchShutter(settings(), locked = false, cameraInFront = true, downRepeatZero = true))
        assertEquals(1, r.shutterTaps)
        assertEquals(listOf(TriggerIdentity.CameraShutter), r.published)
        assertTrue(r.events.none { it.startsWith("haptics") })
    }

    @Test
    fun shutterTapOnlyOnFreshDownAndPublishesOnlyWhenHandled() {
        val r = Recorder()
        val runtime = r.runtimeFor(settings())
        // ACTION_UP still belongs to the shutter path (key stays owned during
        // a camera session) but must not tap again.
        assertTrue(runtime.dispatchShutter(settings(), locked = false, cameraInFront = true, downRepeatZero = false))
        assertEquals(0, r.shutterTaps)

        r.shutterHandled = false
        assertTrue(runtime.dispatchShutter(settings(), locked = false, cameraInFront = true, downRepeatZero = true))
        assertEquals(1, r.shutterTaps)
        assertTrue(r.published.isEmpty())
    }

    @Test
    fun shutterYieldedWhenModeOffLockedOrNoCamera() {
        val r = Recorder()
        val runtime = r.runtimeFor(settings())
        assertFalse(
            runtime.dispatchShutter(
                settings(cameraShutter = false),
                locked = false, cameraInFront = true, downRepeatZero = true,
            ),
        )
        assertFalse(
            runtime.dispatchShutter(
                settings(onlyWhenUnlocked = true),
                locked = true, cameraInFront = true, downRepeatZero = true,
            ),
        )
        assertFalse(
            runtime.dispatchShutter(settings(), locked = false, cameraInFront = false, downRepeatZero = true),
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
