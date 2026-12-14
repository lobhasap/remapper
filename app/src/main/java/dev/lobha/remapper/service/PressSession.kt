package dev.lobha.remapper.service

import dev.lobha.remapper.Trigger

/** One physical key event, translated by the adapter from the platform event. */
internal data class PressKeyEvent(
    val scanCode: Int,
    val keyCode: Int,
    val deviceId: Int,
    val actionDown: Boolean,
    val actionUp: Boolean,
    val repeatCount: Int,
    val eventTimeMs: Long,
)

/** What the adapter should do after feeding one key event to the session. */
internal sealed interface PressOutcome {

    /** Not ours, learning, or guard-blocked: the press passes through to the system. */
    data object PassThrough : PressOutcome

    /** A camera owns this press (shutter tapped on fresh DOWN): consume it fully. */
    data object ShutterOwned : PressOutcome

    /** Normal press on the resolver: consume per the Capture-the-press setting. */
    data class Consumed(val consume: Boolean) : PressOutcome
}

/**
 * The whole physical-press lifecycle behind one seam: key matching
 * (scan code with device-id fallback), learning capture, the latched
 * down-decision (battery guard, then camera shutter, else normal), and
 * multi-press resolution. Previously three pure fragments composed
 * inline by the accessibility adapter — tested apart, composed nowhere
 * tested. One environment snapshot is captured at fresh DOWN
 * ([captureSnapshot]) and governs the whole press: the latch decision,
 * the consumeKey return, and — via [fireSnapshot] — the firing itself,
 * so battery level, lock state or settings flipping between DOWN and
 * resolution cannot split one physical press into two decisions. The
 * adapter only translates events in and outcomes out (deadline
 * scheduling stays an adapter job; firing goes through the runtime
 * seam with the down-time snapshot).
 */
internal class PressSession(
    private val resolver: PressResolver,
    private val latch: KeyDecisionLatch,
    private val storedScanCode: () -> Int,
    private val storedDeviceId: () -> Int,
    private val deviceExists: (Int) -> Boolean,
    private val learning: () -> Boolean,
    private val onLearned: (scanCode: Int, deviceId: Int) -> Unit,
    private val captureSnapshot: () -> PublishContext,
    private val batteryBlocked: (PublishContext) -> Boolean,
    private val shutterOwned: (PublishContext, Boolean) -> Boolean,
) {

    /** Environment snapshot taken at the latest fresh DOWN; null before any press. */
    private var downSnapshot: PublishContext? = null

    fun onKeyEvent(event: PressKeyEvent): PressOutcome {
        if (learning()) {
            if (event.actionDown && event.repeatCount == 0 && isLearnableKeyCode(event.keyCode)) {
                onLearned(event.scanCode, event.deviceId)
            }
            return PressOutcome.PassThrough
        }

        if (!matches(event)) return PressOutcome.PassThrough

        val freshDown = event.actionDown && event.repeatCount == 0

        // One snapshot per physical press, taken at fresh DOWN: repeats
        // and the matching UP reuse it, and firing (at resolution) is
        // handed the same snapshot via fireSnapshot().
        if (freshDown) downSnapshot = captureSnapshot()
        val snapshot = downSnapshot ?: captureSnapshot().also { downSnapshot = it }

        // Latch the DOWN decision: repeats and the matching UP reuse it, so
        // battery level, lock state or camera foreground flipping mid-press
        // cannot split one physical press into two different decisions.
        val decision = latch.decide(event.actionDown, freshDown) {
            when {
                // Fully disabled: leave the press to the system instead of swallowing it.
                batteryBlocked(snapshot) -> KeyDownDecision.BLOCKED

                // In a camera app the key becomes a shutter: "Ignore key"
                // wins on the lock screen, so a pocket press cannot take a photo.
                shutterOwned(snapshot, freshDown) -> KeyDownDecision.SHUTTER

                else -> KeyDownDecision.NORMAL
            }
        }

        return when (decision) {
            KeyDownDecision.BLOCKED -> PressOutcome.PassThrough

            KeyDownDecision.SHUTTER -> {
                resolver.reset()
                PressOutcome.ShutterOwned
            }

            KeyDownDecision.NORMAL -> {
                if (event.actionDown) {
                    if (freshDown) resolver.onDown(event.eventTimeMs)
                } else {
                    resolver.onUp(event.eventTimeMs)
                }
                PressOutcome.Consumed(consume = snapshot.settings.consumeKey)
            }
        }
    }

    /** Runs the press machine forward when a deadline passes; returns what to fire, if anything. */
    fun onTick(nowMs: Long): Trigger? = resolver.onTick(nowMs)

    /** When [onTick] should run next, or null when nothing is pending. */
    fun nextDeadline(): Long? = resolver.nextDeadline()

    /**
     * The down-time snapshot to fire with, or null when no press is in
     * flight. The adapter passes this to the runtime's fire so guards
     * and publishing reuse the press's own snapshot instead of
     * re-reading the environment at resolution time.
     */
    fun fireSnapshot(): PublishContext? = downSnapshot

    fun reset() {
        resolver.reset()
        latch.reset()
        downSnapshot = null
    }

    private fun matches(event: PressKeyEvent): Boolean {
        val scanCode = storedScanCode()
        if (scanCode <= 0) return false
        if (!event.actionDown && !event.actionUp) return false
        if (event.scanCode != scanCode) return false
        val deviceId = storedDeviceId()
        if (deviceId > 0 && event.deviceId != deviceId) {
            // Runtime device ids can change across reboots/updates. If the
            // stored device no longer exists, fall back to scan code alone
            // instead of silently never matching again.
            if (deviceExists(deviceId)) return false
        }
        return true
    }
}
