package dev.lobha.remapper.service

import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomSequenceEngineTest {

    private fun seq(id: String, steps: List<Trigger>, type: ActionType, windowMs: Int = 2000) =
        CustomSequence(id = id, steps = steps, action = ActionSpec(type), windowMs = windowMs)

    private class Harness {
        val ctx = PublishContext(Settings.defaults(), locked = false, levelPercent = 80, saverOn = false)
        var now = 1_000L
        var sequences: List<CustomSequence> = listOf(
            CustomSequence(
                id = "a",
                steps = listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_TWIST),
                action = ActionSpec(ActionType.TORCH),
            ),
        )
        var loadFails = false
        var loads = 0
        val events = mutableListOf<String>()
        var lastRearContext: PublishContext? = null
        var rearHook: (CustomSequence) -> Unit = {}

        val engine = CustomSequenceEngine(
            matcher = SequenceMatcher(),
            loadSequences = {
                loads++
                if (loadFails) throw RuntimeException("load boom")
                sequences
            },
            clock = { now },
            showRear = { seq, publishContext ->
                events += "rear:${seq.id}"
                lastRearContext = publishContext
                rearHook(seq)
            },
            log = {},
        )

        fun fire(
            trigger: Trigger,
            runOutput: (ActionSpec) -> Unit = { events += "out:${it.type}" },
        ) {
            engine.onTrigger(TriggerIdentity.Fired(trigger), ctx, runOutput)
            now += 100
        }
    }

    @Test
    fun completionRunsOutputBeforeRearWithSameSnapshot() {
        val h = Harness()
        h.fire(Trigger.GESTURE_CHOP)
        assertTrue(h.events.isEmpty())

        h.fire(Trigger.GESTURE_TWIST)

        assertEquals(listOf("out:TORCH", "rear:a"), h.events)
        assertSame(h.ctx, h.lastRearContext)
    }

    @Test
    fun nonFiredIdentityIsIgnoredWithoutLoading() {
        val h = Harness()

        h.engine.onTrigger(TriggerIdentity.CameraShutter, h.ctx) { h.events += "out" }

        assertEquals(0, h.loads)
        assertTrue(h.events.isEmpty())
    }

    @Test
    fun loadFailurePreservesMatcherProgress() {
        val h = Harness()
        h.fire(Trigger.GESTURE_CHOP)

        h.loadFails = true
        h.fire(Trigger.GESTURE_TWIST) // load throws: nothing fed, progress kept
        assertTrue(h.events.isEmpty())

        h.loadFails = false
        h.fire(Trigger.GESTURE_TWIST)
        assertEquals(listOf("out:TORCH", "rear:a"), h.events)
    }

    @Test
    fun emptyLoadPreservesMatcherProgress() {
        val h = Harness()
        h.fire(Trigger.GESTURE_CHOP)

        val stored = h.sequences
        h.sequences = emptyList()
        h.fire(Trigger.GESTURE_TWIST)
        assertTrue(h.events.isEmpty())

        h.sequences = stored
        h.fire(Trigger.GESTURE_TWIST)
        assertEquals(listOf("out:TORCH", "rear:a"), h.events)
    }

    @Test
    fun outputFailureStillFlashesRearAndContinuesToNextSequence() {
        val h = Harness()
        h.sequences = listOf(
            seq("a", listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_TWIST), ActionType.TORCH),
            seq("b", listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_TWIST), ActionType.CAMERA),
        )
        h.fire(Trigger.GESTURE_CHOP)

        h.fire(Trigger.GESTURE_TWIST) { spec ->
            h.events += "out:${spec.type}"
            if (spec.type == ActionType.TORCH) throw RuntimeException("output boom")
        }

        assertEquals(listOf("out:TORCH", "rear:a", "out:CAMERA", "rear:b"), h.events)
    }

    @Test
    fun rearFailureDoesNotSkipRemainingSequences() {
        val h = Harness()
        h.sequences = listOf(
            seq("a", listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_TWIST), ActionType.TORCH),
            seq("b", listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_TWIST), ActionType.CAMERA),
        )
        h.rearHook = { s -> if (s.id == "a") throw RuntimeException("rear boom") }
        h.fire(Trigger.GESTURE_CHOP)

        h.fire(Trigger.GESTURE_TWIST)

        assertEquals(listOf("out:TORCH", "rear:a", "out:CAMERA", "rear:b"), h.events)
    }

    @Test
    fun staleStepBeyondWindowDoesNotComplete() {
        val h = Harness()
        h.fire(Trigger.GESTURE_CHOP) // t=1000
        h.now = 1000 + 2001 // past the 2000ms window

        h.fire(Trigger.GESTURE_TWIST)
        assertTrue(h.events.isEmpty())

        // A fresh in-window pair still completes afterwards.
        h.fire(Trigger.GESTURE_CHOP)
        h.fire(Trigger.GESTURE_TWIST)
        assertEquals(listOf("out:TORCH", "rear:a"), h.events)
    }

    @Test
    fun repeatedFirstStepStillCompletesViaMatcherFallback() {
        val h = Harness()
        h.fire(Trigger.GESTURE_CHOP)
        h.fire(Trigger.GESTURE_CHOP)
        h.fire(Trigger.GESTURE_TWIST)

        assertEquals(listOf("out:TORCH", "rear:a"), h.events)
    }
}
