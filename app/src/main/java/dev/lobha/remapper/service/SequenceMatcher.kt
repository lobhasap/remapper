package dev.lobha.remapper.service

import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerIdentity

/**
 * Stateful matcher for user-built trigger chains. Pure logic (time is passed
 * in) so it is JVM-testable. Steps must fire in order, each within the
 * sequence window of the previous step; a wrong trigger restarts the match
 * from that trigger. Completing a sequence resets it (non-overlapping).
 */
internal class SequenceMatcher {

    private class Progress(
        var index: Int = 0,
        var lastMs: Long = 0,
        var steps: List<Trigger> = emptyList(),
    )

    private val progress = mutableMapOf<String, Progress>()

    fun feed(
        trigger: Trigger,
        nowMs: Long,
        sequences: List<CustomSequence>,
    ): List<CustomSequence> {
        val completed = mutableListOf<CustomSequence>()
        for (seq in sequences) {
            if (seq.steps.size < 2) continue
            val st = progress.getOrPut(seq.id) { Progress(steps = seq.steps) }
            if (st.steps != seq.steps) {
                st.index = 0
                st.steps = seq.steps
            }
            if (st.index > 0 && nowMs - st.lastMs > seq.windowMs) {
                st.index = 0
            }
            if (trigger == seq.steps[st.index]) {
                st.index++
                st.lastMs = nowMs
            } else {
                // KMP-style fallback: keep the longest pattern prefix that is
                // a suffix of (matched prefix + this trigger), so repeated
                // inputs like Chop,Chop,Chop,Twist still complete
                // [Chop,Chop,Twist] instead of resetting to zero/one.
                val window = seq.steps.subList(0, st.index) + trigger
                var k = minOf(window.size, seq.steps.size)
                while (k > 0 && seq.steps.subList(0, k) != window.takeLast(k)) k--
                st.index = k
                if (k > 0) st.lastMs = nowMs
            }
            if (st.index >= seq.steps.size) {
                completed.add(seq)
                st.index = 0
                st.lastMs = nowMs
            }
        }
        val ids = sequences.map { it.id }.toSet()
        progress.keys.retainAll(ids)
        return completed
    }

    fun reset() {
        progress.clear()
    }
}

/**
 * Runs completed custom sequences: fires the sequence output action and
 * flashes its rear-panel animation. Individual steps still fire their
 * own mapped actions through the dispatcher (both-fire semantics).
 *
 * The whole composition sits behind this one seam: sequence loading,
 * the clock, feeding the [SequenceMatcher], and per-sequence
 * output-then-rear ordering with failure isolation are injected ports,
 * so ordering and failure semantics are JVM-testable instead of hiding
 * in an Android-locked object. A failed load (or an empty list) feeds
 * nothing and preserves matcher progress, exactly as before. The
 * matcher instance is shared across runtimes by the factory in
 * [TriggerRuntime] — a chain mixing key and gesture steps feeds one
 * matcher, as the old singleton did.
 */
internal class CustomSequenceEngine(
    private val matcher: SequenceMatcher,
    private val loadSequences: () -> List<CustomSequence>,
    private val clock: () -> Long,
    private val showRear: (CustomSequence, PublishContext?) -> Unit,
    private val log: (String) -> Unit = {},
) {

    fun onTrigger(
        identity: TriggerIdentity,
        publishContext: PublishContext? = null,
        runOutput: (ActionSpec) -> Unit,
    ) {
        if (identity !is TriggerIdentity.Fired) return
        val sequences = try {
            loadSequences()
        } catch (t: Throwable) {
            log("load sequences failed: ${t.message}")
            return
        }
        if (sequences.isEmpty()) return
        val completed = matcher.feed(identity.trigger, clock(), sequences)
        for (seq in completed) {
            log("sequence complete ${seq.stepsLabel} -> ${seq.action.display}")
            // Output first, rear flash second (both-fire order), each
            // isolated: one sequence's failure must neither skip its own
            // rear flash nor the remaining completions.
            try {
                runOutput(seq.action)
            } catch (t: Throwable) {
                log("sequence action failed: ${t.message}")
            }
            try {
                showRear(seq, publishContext)
            } catch (t: Throwable) {
                log("sequence rear flash failed: ${t.message}")
            }
        }
    }
}
