package dev.lobha.remapper.service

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

        fun runtime(
            env: (Trigger) -> TriggerEnvironment,
            tapShutter: () -> Boolean = { false },
        ) = TriggerRuntime(
            environment = env,
            publish = { identity, _ ->
                published += identity
                events += "publish"
            },
            tickHaptics = { events += "haptics:$it" },
            runAction = { events += "run:${it.type}" },
            tapShutter = tapShutter,
        )
    }

    private fun env(
        settings: Settings = Settings.defaults(),
        action: ActionSpec = ActionSpec(ActionType.TORCH),
        locked: Boolean = false,
        level: Int = 100,
        saver: Boolean = false,
    ) = TriggerEnvironment(settings, action, locked, level, saver)

    @Test
    fun fireAssemblesEnvironmentAndRunsBeforePublishing() {
        val rec = Recorder()
        val runtime = rec.runtime(env = { env() })

        val ran = runtime.fire(TriggerInput.KEY, Trigger.KEY_SINGLE)

        assertTrue(ran)
        assertEquals(listOf(TriggerIdentity.Fired(Trigger.KEY_SINGLE)), rec.published)
        assertEquals(listOf("haptics:2", "run:TORCH", "publish"), rec.events)
    }

    @Test
    fun fireBlockedByBatteryPublishesNothing() {
        val rec = Recorder()
        val settings = Settings.defaults().copy(batteryGuard = true, batteryGuardPercent = 20)
        val runtime = rec.runtime(env = { env(settings = settings, level = 5) })

        assertFalse(runtime.fire(TriggerInput.KEY, Trigger.KEY_DOUBLE))
        assertTrue(rec.events.isEmpty())
        assertTrue(rec.published.isEmpty())
    }

    @Test
    fun gestureCachedPauseBlocksDespiteHealthyLiveSignals() {
        val rec = Recorder()
        val settings = Settings.defaults().copy(batteryGuard = true, batteryGuardPercent = 20)
        val runtime = rec.runtime(env = { env(settings = settings, level = 100) })

        assertFalse(
            runtime.fire(TriggerInput.GESTURE, Trigger.GESTURE_CHOP, gestureBatteryPaused = true),
        )
        assertTrue(rec.events.isEmpty())
    }

    @Test
    fun environmentIsReadPerFireNotCachedAtConstruction() {
        val rec = Recorder()
        var next = ActionSpec(ActionType.TORCH)
        val runtime = rec.runtime(env = { env(action = next) })

        runtime.fire(TriggerInput.KEY, Trigger.KEY_SINGLE)
        next = ActionSpec(ActionType.CAMERA)
        runtime.fire(TriggerInput.KEY, Trigger.KEY_SINGLE)

        assertEquals(listOf("haptics:2", "run:TORCH", "publish", "haptics:2", "run:CAMERA", "publish"), rec.events)
    }

    @Test
    fun shutterDelegatesAndPublishesOnlyWhenTapLands() {
        val recOk = Recorder()
        val runtimeOk = recOk.runtime(env = { env() }, tapShutter = { true })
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
        val runtimeFail = recFail.runtime(env = { env() }, tapShutter = { false })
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
}
