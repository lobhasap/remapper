package dev.lobha.remapper.service

import android.content.Context
import android.util.Log
import dev.lobha.remapper.Config
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerIdentity
import dev.lobha.remapper.action.ActionRunner
import dev.lobha.remapper.action.KeyActions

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
                st.index = if (trigger == seq.steps.first()) 1 else 0
                if (st.index == 1) st.lastMs = nowMs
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

    fun onTrigger(context: Context, actions: KeyActions?, identity: TriggerIdentity) {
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
                ActionRunner.run(app, actions, seq.action)
            } catch (t: Throwable) {
                Log.w(TAG, "sequence action failed", t)
            }
            BackMatrixDisplay.showCustom(app, seq)
        }
    }
}
