package dev.lobha.remapper.service

import dev.lobha.remapper.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PressResolverTest {

    private fun resolver() = PressResolver(longPressMs = 450, multiPressMs = 320)

    @Test
    fun latchReusesDownDecisionForRepeatsAndUp() {
        val latch = KeyDecisionLatch()
        var calls = 0
        val fresh = {
            calls++
            KeyDownDecision.BLOCKED
        }

        assertEquals(KeyDownDecision.BLOCKED, latch.decide(isDown = true, freshDown = true, fresh = fresh))
        assertEquals(KeyDownDecision.BLOCKED, latch.decide(isDown = true, freshDown = false, fresh = fresh))
        assertEquals(1, calls)
        // UP consumes the latch without recomputing.
        assertEquals(KeyDownDecision.BLOCKED, latch.decide(isDown = false, freshDown = false, fresh = fresh))
        assertEquals(1, calls)
        // Next UP has no latch: computes fresh.
        assertEquals(KeyDownDecision.BLOCKED, latch.decide(isDown = false, freshDown = false, fresh = fresh))
        assertEquals(2, calls)
    }

    @Test
    fun latchResetDropsDecision() {
        val latch = KeyDecisionLatch()
        latch.decide(isDown = true, freshDown = true) { KeyDownDecision.SHUTTER }
        latch.reset()
        var calls = 0
        val decision = latch.decide(isDown = false, freshDown = false) {
            calls++
            KeyDownDecision.NORMAL
        }
        assertEquals(KeyDownDecision.NORMAL, decision)
        assertEquals(1, calls)
    }

    @Test
    fun onlyKeycodeUnknownIsLearnable() {
        // Nothing Phone (3) reports KEYCODE_UNKNOWN (0); other devices may
        // report a real code for the same key. Both learn; system keys never do.
        assertTrue(isLearnableKeyCode(0))
        assertTrue(isLearnableKeyCode(9999))
        assertFalse(isLearnableKeyCode(24)) // volume down
        assertFalse(isLearnableKeyCode(25)) // volume up
        assertFalse(isLearnableKeyCode(26)) // power
        // Dedicated buttons on other brands stay learnable: claiming a
        // camera/assist/headset key is exactly what Learn is for there.
        assertTrue(isLearnableKeyCode(27)) // camera key
        assertTrue(isLearnableKeyCode(79)) // headset hook
        assertTrue(isLearnableKeyCode(219)) // assist
        assertFalse(isLearnableKeyCode(3)) // home
        assertFalse(isLearnableKeyCode(164)) // volume mute
        assertFalse(isLearnableKeyCode(85)) // media play/pause
        assertFalse(isLearnableKeyCode(80)) // camera focus
        assertFalse(isLearnableKeyCode(62)) // space (keyboard)
        assertFalse(isLearnableKeyCode(61)) // tab (keyboard)
        assertFalse(isLearnableKeyCode(168)) // zoom in
    }

    @Test
    fun singlePressResolvesAfterTheWindow() {
        val r = resolver()
        r.onDown(1000)
        r.onUp(1100)

        assertNull(r.onTick(1100 + 319))
        assertEquals(Trigger.KEY_SINGLE, r.onTick(1100 + 320))
    }

    @Test
    fun doublePressResolvesAsDouble() {
        val r = resolver()
        r.onDown(1000)
        r.onUp(1050)
        r.onDown(1150)
        r.onUp(1200)

        assertEquals(Trigger.KEY_DOUBLE, r.onTick(1200 + 320))
    }

    @Test
    fun triplePressResolvesAsTriple() {
        val r = resolver()
        repeat(3) { i ->
            r.onDown(1000L + i * 100)
            r.onUp(1050L + i * 100)
        }

        assertEquals(Trigger.KEY_TRIPLE, r.onTick(1250 + 320))
    }

    @Test
    fun fourPressesStillResolveAsTriple() {
        val r = resolver()
        repeat(4) { i ->
            r.onDown(1000L + i * 100)
            r.onUp(1050L + i * 100)
        }

        assertEquals(Trigger.KEY_TRIPLE, r.onTick(1350 + 320))
    }

    @Test
    fun longPressFiresWhileHeldAtTheThreshold() {
        val r = resolver()
        r.onDown(1000)

        assertNull(r.onTick(1000 + 449))
        assertEquals(Trigger.KEY_LONG, r.onTick(1000 + 450))
    }

    @Test
    fun releaseAfterLongDoesNotFireAgain() {
        val r = resolver()
        r.onDown(1000)
        assertEquals(Trigger.KEY_LONG, r.onTick(1450))

        r.onUp(1500)
        assertNull(r.onTick(2000))
    }

    @Test
    fun nextDeadlineTracksHoldThenWindowThenNothing() {
        val r = resolver()
        assertNull(r.nextDeadline())

        r.onDown(1000)
        assertEquals(1450L, r.nextDeadline())

        r.onUp(1100)
        assertEquals(1420L, r.nextDeadline())

        r.onTick(1420)
        assertNull(r.nextDeadline())
    }

    @Test
    fun newPressJoinsThePendingWindowInsteadOfResolvingEarly() {
        val r = resolver()
        r.onDown(1000)
        r.onUp(1050)
        r.onDown(1100)

        // The first tap must not resolve as single while the second press is held.
        assertNull(r.onTick(1370))

        r.onUp(1400)
        assertEquals(Trigger.KEY_DOUBLE, r.onTick(1720))
    }

    @Test
    fun longPressWinsOverAPendingCount() {
        val r = resolver()
        r.onDown(1000)
        r.onUp(1050)
        r.onDown(1100)

        assertEquals(Trigger.KEY_LONG, r.onTick(1550))
        r.onUp(1600)
        assertNull(r.onTick(2000))
    }

    @Test
    fun resetForgetsAHalfFinishedGesture() {
        val r = resolver()
        r.onDown(1000)
        r.onUp(1050)

        r.reset()

        assertNull(r.onTick(1400))
        assertNull(r.nextDeadline())
    }

    @Test
    fun tickWithoutAnyPressDoesNothing() {
        assertNull(resolver().onTick(5000))
    }

    @Test
    fun aSecondLongPressFiresAgain() {
        val r = resolver()
        r.onDown(1000)
        assertEquals(Trigger.KEY_LONG, r.onTick(1450))
        r.onUp(1500)

        r.onDown(2000)
        assertEquals(Trigger.KEY_LONG, r.onTick(2450))
    }
}
