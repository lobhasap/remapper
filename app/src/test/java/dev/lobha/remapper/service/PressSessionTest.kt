package dev.lobha.remapper.service

import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PressSessionTest {

    private class Harness(
        var scanCode: Int = 250,
        var deviceId: Int = 7,
        var learning: Boolean = false,
        var consumeKey: Boolean = true,
        var batteryBlocked: Boolean = false,
        var shutter: Boolean = false,
        var deviceKnown: Boolean = true,
    ) {
        val learned = mutableListOf<Pair<Int, Int>>()
        var batteryCalls = 0
        var shutterCalls = 0
        var captures = 0

        val session = PressSession(
            resolver = PressResolver(longPressMs = 450, multiPressMs = 320),
            latch = KeyDecisionLatch(),
            storedScanCode = { scanCode },
            storedDeviceId = { deviceId },
            deviceExists = { deviceKnown },
            learning = { learning },
            onLearned = { scan, dev -> learned += scan to dev },
            captureSnapshot = {
                captures++
                PublishContext(
                    settings = Settings.defaults().copy(consumeKey = consumeKey),
                    locked = false,
                    levelPercent = 80,
                    saverOn = false,
                )
            },
            batteryBlocked = {
                batteryCalls++
                batteryBlocked
            },
            shutterOwned = { _, _ ->
                shutterCalls++
                shutter
            },
        )

        fun down(
            scan: Int = 250,
            keyCode: Int = 0,
            dev: Int = 7,
            repeat: Int = 0,
            at: Long = 1000L,
        ): PressOutcome = session.onKeyEvent(
            PressKeyEvent(scan, keyCode, dev, actionDown = true, actionUp = false, repeat, at),
        )

        fun up(at: Long, scan: Int = 250, dev: Int = 7): PressOutcome = session.onKeyEvent(
            PressKeyEvent(scan, 0, dev, actionDown = false, actionUp = true, 0, at),
        )
    }

    @Test
    fun unmatchedScanCodePassesThrough() {
        val h = Harness()
        assertEquals(PressOutcome.PassThrough, h.down(scan = 999))
        assertNull(h.session.nextDeadline())
    }

    @Test
    fun noStoredScanCodePassesThrough() {
        val h = Harness(scanCode = 0)
        assertEquals(PressOutcome.PassThrough, h.down())
    }

    @Test
    fun deviceMismatchWithKnownDevicePassesThrough() {
        val h = Harness(deviceKnown = true)
        assertEquals(PressOutcome.PassThrough, h.down(dev = 8))
    }

    @Test
    fun deviceMismatchWithGoneDeviceFallsBackToScanCode() {
        val h = Harness(deviceKnown = false)
        assertEquals(PressOutcome.Consumed(consume = true), h.down(dev = 8))
    }

    @Test
    fun nonDownUpActionPassesThrough() {
        val h = Harness()
        val outcome = h.session.onKeyEvent(
            PressKeyEvent(250, 0, 7, actionDown = false, actionUp = false, 0, 1000L),
        )
        assertEquals(PressOutcome.PassThrough, outcome)
    }

    @Test
    fun learningCapturesOnlyFreshLearnableDowns() {
        val h = Harness(learning = true)

        assertEquals(PressOutcome.PassThrough, h.down())
        assertEquals(listOf(250 to 7), h.learned)

        // Repeats and system keys are not captured.
        assertEquals(PressOutcome.PassThrough, h.down(repeat = 1, at = 1100))
        assertEquals(PressOutcome.PassThrough, h.down(keyCode = 24, at = 1200)) // volume down
        assertEquals(1, h.learned.size)
    }

    @Test
    fun batteryBlockedDecisionLatchesForTheWholePress() {
        val h = Harness(batteryBlocked = true)

        assertEquals(PressOutcome.PassThrough, h.down())
        // Battery recovers mid-press: the UP still replays BLOCKED without
        // re-evaluating the verdict.
        h.batteryBlocked = false
        assertEquals(PressOutcome.PassThrough, h.up(at = 1100))
        assertEquals(1, h.batteryCalls)
    }

    @Test
    fun shutterOwnsPressAndClearsPendingResolution() {
        val h = Harness()
        h.down(at = 1000)
        h.up(at = 1100)
        assertEquals(1420L, h.session.nextDeadline())

        h.shutter = true
        assertEquals(PressOutcome.ShutterOwned, h.down(at = 1200))
        assertNull(h.session.nextDeadline())
    }

    @Test
    fun singlePressResolvesAfterWindow() {
        val h = Harness()
        assertEquals(PressOutcome.Consumed(consume = true), h.down(at = 1000))
        assertEquals(PressOutcome.Consumed(consume = true), h.up(at = 1100))
        assertEquals(1420L, h.session.nextDeadline())

        assertEquals(Trigger.KEY_SINGLE, h.session.onTick(1420))
        assertNull(h.session.nextDeadline())
    }

    @Test
    fun consumeKeyFalsePropagates() {
        val h = Harness(consumeKey = false)
        assertEquals(PressOutcome.Consumed(consume = false), h.down())
    }

    @Test
    fun doublePressResolvesWithinWindow() {
        val h = Harness()
        h.down(at = 1000)
        h.up(at = 1100)
        h.down(at = 1200)
        h.up(at = 1300)

        assertEquals(Trigger.KEY_DOUBLE, h.session.onTick(1620))
    }

    @Test
    fun longPressFiresWhileHeld() {
        val h = Harness()
        h.down(at = 1000)
        assertEquals(1450L, h.session.nextDeadline())
        assertEquals(Trigger.KEY_LONG, h.session.onTick(1450))
        // Release after long-fire resolves nothing more.
        assertEquals(PressOutcome.Consumed(consume = true), h.up(at = 1500))
        assertNull(h.session.onTick(2000))
    }

    @Test
    fun resetClearsPendingResolution() {
        val h = Harness()
        h.down(at = 1000)
        h.up(at = 1100)
        assertTrue(h.session.nextDeadline() != null)

        h.session.reset()

        assertNull(h.session.nextDeadline())
        assertNull(h.session.onTick(5000))
    }

    @Test
    fun snapshotCapturedOnceAtDownAndReusedForUp() {
        val h = Harness()
        h.down(at = 1000)
        assertEquals(1, h.captures)
        val atDown = h.session.fireSnapshot()
        assertEquals(false, atDown?.locked)
        assertEquals(80, atDown?.levelPercent)

        // Environment flips mid-press: UP reuses the down snapshot
        // (consumeKey from capture time) without recapturing.
        h.consumeKey = false
        assertEquals(PressOutcome.Consumed(consume = true), h.up(at = 1100))
        assertEquals(1, h.captures)
        assertEquals(atDown, h.session.fireSnapshot())
    }

    @Test
    fun freshDownRecapturesSnapshot() {
        val h = Harness()
        h.down(at = 1000)
        h.up(at = 1100)

        h.consumeKey = false
        h.down(at = 1200)

        assertEquals(2, h.captures)
        assertEquals(false, h.session.fireSnapshot()?.settings?.consumeKey)
    }

    @Test
    fun resetClearsFireSnapshot() {
        val h = Harness()
        assertNull(h.session.fireSnapshot())

        h.down(at = 1000)
        assertTrue(h.session.fireSnapshot() != null)

        h.session.reset()
        assertNull(h.session.fireSnapshot())
    }
}
