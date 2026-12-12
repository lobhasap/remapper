package dev.lobha.remapper.service

import dev.lobha.remapper.ActionParams
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.CustomSequenceCodec
import dev.lobha.remapper.RearTextStyle
import dev.lobha.remapper.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SequenceMatcherTest {

    private fun seq(
        steps: List<Trigger>,
        windowMs: Int = 2000,
    ) = CustomSequence(
        id = "s1",
        steps = steps,
        action = ActionSpec(ActionType.TORCH),
        windowMs = windowMs,
    )

    @Test
    fun completesInOrderWithinWindow() {
        val matcher = SequenceMatcher()
        val s = seq(listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_TWIST))
        assertTrue(matcher.feed(Trigger.GESTURE_CHOP, 0, listOf(s)).isEmpty())
        assertEquals(listOf(s), matcher.feed(Trigger.GESTURE_TWIST, 1500, listOf(s)))
    }

    @Test
    fun expiredWindowDoesNotComplete() {
        val matcher = SequenceMatcher()
        val s = seq(listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_TWIST))
        matcher.feed(Trigger.GESTURE_CHOP, 0, listOf(s))
        assertTrue(matcher.feed(Trigger.GESTURE_TWIST, 2001, listOf(s)).isEmpty())
    }

    @Test
    fun wrongStepResetsButFirstStepRestarts() {
        val matcher = SequenceMatcher()
        val s = seq(listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_TWIST))
        matcher.feed(Trigger.GESTURE_CHOP, 0, listOf(s))
        // Wrong step resets progress.
        assertTrue(matcher.feed(Trigger.GESTURE_FLIP, 100, listOf(s)).isEmpty())
        assertTrue(matcher.feed(Trigger.GESTURE_TWIST, 200, listOf(s)).isEmpty())
        // Restarting with the first step works.
        matcher.feed(Trigger.GESTURE_CHOP, 300, listOf(s))
        matcher.feed(Trigger.GESTURE_CHOP, 400, listOf(s))
        assertEquals(listOf(s), matcher.feed(Trigger.GESTURE_TWIST, 500, listOf(s)))
    }

    @Test
    fun repeatedPrefixFallsBackKmpStyle() {
        val matcher = SequenceMatcher()
        val s = seq(listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_CHOP, Trigger.GESTURE_TWIST))
        matcher.feed(Trigger.GESTURE_CHOP, 0, listOf(s))
        matcher.feed(Trigger.GESTURE_CHOP, 100, listOf(s))
        // Third chop is a mismatch for step 3, but KMP fallback keeps the
        // two-chop prefix alive instead of resetting.
        assertTrue(matcher.feed(Trigger.GESTURE_CHOP, 200, listOf(s)).isEmpty())
        assertEquals(listOf(s), matcher.feed(Trigger.GESTURE_TWIST, 300, listOf(s)))
    }

    @Test
    fun repeatedStepSequencesFireNonOverlapping() {
        val matcher = SequenceMatcher()
        val s = seq(listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_CHOP))
        assertTrue(matcher.feed(Trigger.GESTURE_CHOP, 0, listOf(s)).isEmpty())
        assertEquals(listOf(s), matcher.feed(Trigger.GESTURE_CHOP, 100, listOf(s)))
        assertTrue(matcher.feed(Trigger.GESTURE_CHOP, 200, listOf(s)).isEmpty())
        assertEquals(listOf(s), matcher.feed(Trigger.GESTURE_CHOP, 300, listOf(s)))
    }

    @Test
    fun singleStepSequencesNeverComplete() {
        val matcher = SequenceMatcher()
        val s = seq(listOf(Trigger.KEY_SINGLE))
        assertTrue(matcher.feed(Trigger.KEY_SINGLE, 0, listOf(s)).isEmpty())
        assertTrue(matcher.feed(Trigger.KEY_SINGLE, 100, listOf(s)).isEmpty())
    }
}

class CustomSequenceCodecTest {

    @Test
    fun roundTripPreservesEverything() {
        val seq = CustomSequence(
            id = "abc-123",
            steps = listOf(Trigger.GESTURE_CHOP, Trigger.KEY_DOUBLE, Trigger.GESTURE_FLIP),
            action = ActionSpec(ActionType.OPEN_APP, ActionParams.App("com.example.app", "My App|X")),
            rearText = "HI there!",
            rearStyle = RearTextStyle.SCROLL,
            windowMs = 3000,
        )
        assertEquals(seq, CustomSequenceCodec.decode(CustomSequenceCodec.encode(seq)))
    }

    @Test
    fun decodeRejectsGarbage() {
        assertNull(CustomSequenceCodec.decode("not-a-sequence"))
        assertNull(CustomSequenceCodec.decode(""))
        assertNull(CustomSequenceCodec.decode("a|b|c"))
    }
}
