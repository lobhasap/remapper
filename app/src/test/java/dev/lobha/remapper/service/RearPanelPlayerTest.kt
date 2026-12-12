package dev.lobha.remapper.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RearPanelPlayerTest {

    private class FakePanel : RearPanelPort {
        private var connectCallback: (() -> Unit)? = null
        val shown = mutableListOf<List<RearCell>>()
        var closes = 0

        override fun connect(onConnected: () -> Unit) {
            connectCallback = onConnected
        }

        fun fireConnected() {
            connectCallback?.invoke()
        }

        override fun showFrame(frame: List<RearCell>) {
            shown += frame
        }

        override fun close() {
            closes++
        }
    }

    private class FakeScheduler : RearScheduler {
        val queue = mutableListOf<Runnable>()

        override fun postDelayed(action: Runnable, delayMs: Long) {
            queue += action
        }

        override fun removeCallbacks(action: Runnable) {
            queue.removeAll { it === action }
        }

        fun runNext(): Boolean {
            if (queue.isEmpty()) return false
            queue.removeAt(0).run()
            return true
        }
    }

    private val frames = listOf(
        listOf(RearCell(1, 1, 1f)),
        listOf(RearCell(2, 2, 1f)),
        listOf(RearCell(3, 3, 1f)),
    )

    private fun gate(
        batteryPaused: Boolean = false,
        scheduleBlocked: Boolean = false,
        toggledOff: Boolean = false,
    ) = RearGateSnapshot(batteryPaused, scheduleBlocked, toggledOff)

    private fun player(
        panel: FakePanel,
        scheduler: FakeScheduler,
        gate: () -> RearGateSnapshot,
        logs: MutableList<String> = mutableListOf(),
    ) = RearPanelPlayer(panel, scheduler, gate) { logs += it }

    @Test
    fun automaticBlockedByToggleNeverConnects() {
        val panel = FakePanel()
        val scheduler = FakeScheduler()
        val logs = mutableListOf<String>()
        val player = player(panel, scheduler, { gate(toggledOff = true) }, logs)

        player.show(frames, RearPlayMode.AUTOMATIC)
        panel.fireConnected()

        assertTrue(panel.shown.isEmpty())
        assertTrue(logs.any { it.contains("blocked") })
    }

    @Test
    fun previewIgnoresToggleAndScheduleButStopsOnBattery() {
        val panel = FakePanel()
        val scheduler = FakeScheduler()
        var snapshot = gate(scheduleBlocked = true, toggledOff = true)
        val player = player(panel, scheduler, { snapshot })

        player.show(frames, RearPlayMode.PREVIEW)
        panel.fireConnected()
        assertEquals(1, panel.shown.size)

        scheduler.runNext()
        assertEquals(2, panel.shown.size)

        snapshot = gate(batteryPaused = true, scheduleBlocked = true, toggledOff = true)
        scheduler.runNext()
        assertEquals(1, panel.closes)
        assertEquals(2, panel.shown.size)
    }

    @Test
    fun showWhileDisconnectedQueuesLatestOnly() {
        val panel = FakePanel()
        val scheduler = FakeScheduler()
        val player = player(panel, scheduler, { gate() })
        val other = listOf(listOf(RearCell(9, 9, 1f)))

        player.show(frames, RearPlayMode.AUTOMATIC)
        player.show(other, RearPlayMode.AUTOMATIC)
        panel.fireConnected()

        assertEquals(listOf(other[0]), panel.shown)
    }

    @Test
    fun frameLoopAdvancesThenCloseFires() {
        val panel = FakePanel()
        val scheduler = FakeScheduler()
        val player = player(panel, scheduler, { gate() })

        player.show(frames, RearPlayMode.AUTOMATIC)
        panel.fireConnected()
        assertEquals(listOf(frames[0]), panel.shown)

        scheduler.runNext()
        assertEquals(listOf(frames[0], frames[1]), panel.shown)

        scheduler.runNext()
        assertEquals(1, panel.closes)
    }

    @Test
    fun finalFrameIsHeldInsteadOfRestarting() {
        val panel = FakePanel()
        val scheduler = FakeScheduler()
        val player = player(panel, scheduler, { gate() })

        player.show(frames, RearPlayMode.AUTOMATIC)
        panel.fireConnected()
        scheduler.runNext()
        // Keep the frame tick ahead of the close tick (the fake scheduler
        // is FIFO, not timed) and advance well past the pattern's end.
        repeat(5) {
            scheduler.queue.reverse()
            scheduler.runNext()
        }
        assertEquals(
            listOf(frames[0], frames[1], frames[2], frames[2], frames[2], frames[2], frames[2]),
            panel.shown,
        )
    }

    @Test
    fun scheduleBlockMidPlaybackClears() {
        val panel = FakePanel()
        val scheduler = FakeScheduler()
        var snapshot = gate()
        val player = player(panel, scheduler, { snapshot })

        player.show(frames, RearPlayMode.AUTOMATIC)
        panel.fireConnected()
        assertEquals(1, panel.shown.size)

        snapshot = gate(scheduleBlocked = true)
        scheduler.runNext()

        assertEquals(1, panel.closes)
        assertEquals(1, panel.shown.size)
    }
}
