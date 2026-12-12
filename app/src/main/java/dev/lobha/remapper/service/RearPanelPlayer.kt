package dev.lobha.remapper.service

/**
 * The seam to the physical rear panel: connect (registration-gated), show one
 * frame of cells, close. Production adapter drives Nothing's GDK; tests use a
 * recording fake.
 */
internal interface RearPanelPort {
    /** Invokes [onConnected] only once the panel is registered and ready. */
    fun connect(onConnected: () -> Unit)

    fun showFrame(frame: List<RearCell>)

    fun close()
}

/** Delayed-callback scheduler seam (a Handler in production, manual in tests). */
internal interface RearScheduler {
    fun postDelayed(action: Runnable, delayMs: Long)

    fun removeCallbacks(action: Runnable)
}

/** Why a show may currently be blocked, sampled fresh at show time and per frame. */
internal data class RearGateSnapshot(
    val batteryPaused: Boolean,
    val scheduleBlocked: Boolean,
    val toggledOff: Boolean,
)

/** Automatic flashes obey every gate; an explicit preview only obeys the battery guard. */
internal enum class RearPlayMode { AUTOMATIC, PREVIEW }

/**
 * Owns rear-panel playback: gating, the single pending slot while the panel
 * connects, the frame loop, and the timed clear. Pure Kotlin behind the
 * [RearPanelPort] and [RearScheduler] seams, so the calling conventions that
 * used to live in callers' heads (preview bypass, mid-animation clears,
 * queue-while-disconnected) are testable here.
 */
internal class RearPanelPlayer(
    private val panel: RearPanelPort,
    private val scheduler: RearScheduler,
    private val gate: () -> RearGateSnapshot,
    private val log: (String) -> Unit = {},
) {

    private var pending: List<List<RearCell>>? = null
    private var pendingMode: RearPlayMode = RearPlayMode.AUTOMATIC
    private var frameIndex = 0

    private val closeRunnable = Runnable { closeNow() }

    private val frameRunnable = object : Runnable {
        override fun run() {
            val frames = pending ?: return
            if (!allowed(pendingMode, gate())) {
                log("cleared early by gate")
                closeNow()
                return
            }
            try {
                // Clamp at the final frame: patterns complete within the
                // show window and then hold their end state instead of
                // restarting partway through (frame ticks continue so the
                // gate is still re-checked every frame).
                panel.showFrame(frames[minOf(frameIndex, frames.size - 1)])
                frameIndex++
            } catch (t: Throwable) {
                log("frame failed: ${t.message}")
                pending = null
                return
            }
            scheduler.postDelayed(this, FRAME_MS)
        }
    }

    fun show(frames: List<List<RearCell>>, mode: RearPlayMode) {
        if (frames.isEmpty()) return
        if (!allowed(mode, gate())) {
            log("blocked mode=$mode gate=${gate()}")
            return
        }
        pending = frames
        pendingMode = mode
        frameIndex = 0
        panel.connect {
            startPlayback()
        }
        scheduler.removeCallbacks(closeRunnable)
        scheduler.postDelayed(closeRunnable, SHOW_MS)
    }

    private fun allowed(mode: RearPlayMode, gate: RearGateSnapshot): Boolean = when (mode) {
        RearPlayMode.PREVIEW -> !gate.batteryPaused
        RearPlayMode.AUTOMATIC -> !gate.batteryPaused && !gate.scheduleBlocked && !gate.toggledOff
    }

    private fun startPlayback() {
        val frames = pending ?: return
        if (!allowed(pendingMode, gate())) {
            log("blocked at playback start mode=$pendingMode")
            closeNow()
            return
        }
        scheduler.removeCallbacks(frameRunnable)
        scheduler.removeCallbacks(closeRunnable)
        try {
            panel.showFrame(frames[0])
            frameIndex = 1
            log("show frames=${frames.size} cells=${frames[0].size}")
        } catch (t: Throwable) {
            log("show failed: ${t.message}")
            pending = null
            return
        }
        scheduler.postDelayed(frameRunnable, FRAME_MS)
        scheduler.postDelayed(closeRunnable, SHOW_MS)
    }

    private fun closeNow() {
        scheduler.removeCallbacks(closeRunnable)
        scheduler.removeCallbacks(frameRunnable)
        pending = null
        try {
            panel.close()
        } catch (t: Throwable) {
            log("close failed: ${t.message}")
            return
        }
        log("cleared")
    }

    companion object {
        const val FRAME_MS = 110L
        const val SHOW_MS = 2000L
    }
}
