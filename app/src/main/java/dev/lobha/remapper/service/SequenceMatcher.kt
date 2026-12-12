package dev.lobha.remapper.service

import android.content.Context
import android.util.Log
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.Config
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
 * flashes its rear-panel animation. Individual steps still fire their own
 * mapped actions through the dispatcher (both-fire semantics).
 */
internal object CustomSequenceEngine {

    private const val TAG = "CustomSeq"

    private val matcher = SequenceMatcher()

    fun onTrigger(
        context: Context,
        identity: TriggerIdentity,
        publishContext: PublishContext? = null,
        runOutput: (ActionSpec) -> Unit,
    ) {
        if (identity !is TriggerIdentity.Fired) return
        val app = context.applicationContext
        val sequences = try {
            Config(app).customSequences()
        } catch (t: Throwable) {
            Log.w(TAG, "load sequences failed", t)
            return
        }
        if (sequences.isEmpty()) return
        val completed = matcher.feed(identity.trigger, System.currentTimeMillis(), sequences)
        for (seq in completed) {
            Log.d(TAG, "sequence complete ${seq.stepsLabel} -> ${seq.action.display}")
            try {
                runOutput(seq.action)
            } catch (t: Throwable) {
                Log.w(TAG, "sequence action failed", t)
            }
            BackMatrixDisplay.showCustom(app, seq, publishContext)
        }
    }
}
