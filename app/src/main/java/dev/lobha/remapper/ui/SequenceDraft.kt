package dev.lobha.remapper.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.RearTextStyle
import dev.lobha.remapper.Trigger

/**
 * Editing state for one custom sequence: the steps being chained, the
 * output action, and the optional rear-panel text. Owns the builder rules
 * (2–5 steps, 16-character rear text, save validity, and the
 * Do-nothing-step warning derived from dispatch semantics: a step mapped
 * to Do nothing is never published, so it can never advance a chain) so
 * the composable only renders it and the rules are unit-testable through
 * this interface. The matcher and codec keep their own defensive bounds;
 * the draft is the one owner of the editor-facing rules.
 */
internal class SequenceDraft {

    var steps: List<Trigger> by mutableStateOf(emptyList())
        private set

    var action: ActionSpec by mutableStateOf(ActionSpec())
        private set

    var rearText: String by mutableStateOf("")
        private set

    var rearStyle: RearTextStyle by mutableStateOf(RearTextStyle.STATIC)
        private set

    fun openNew() {
        steps = emptyList()
        action = ActionSpec()
        rearText = ""
        rearStyle = RearTextStyle.STATIC
    }

    fun openExisting(sequence: CustomSequence) {
        steps = sequence.steps
        action = sequence.action
        rearText = sequence.rearText
        rearStyle = sequence.rearStyle
    }

    fun addStep(trigger: Trigger) {
        if (canAddStep) steps = steps + trigger
    }

    fun removeStepAt(index: Int) {
        steps = steps.toMutableList().also { it.removeAt(index) }
    }

    fun updateAction(spec: ActionSpec) {
        action = spec
    }

    fun updateRearText(text: String) {
        rearText = text.take(MAX_REAR_TEXT)
    }

    fun updateRearStyle(style: RearTextStyle) {
        rearStyle = style
    }

    val canAddStep: Boolean get() = steps.size < MAX_STEPS

    val canSave: Boolean get() = steps.size in MIN_STEPS..MAX_STEPS

    /** Labels like "2 (Twist)" for steps mapped to Do nothing, which never advance a chain. */
    fun doNothingStepLabels(actions: Map<Trigger, ActionSpec>): List<String> =
        steps.mapIndexedNotNull { index, step ->
            if ((actions[step] ?: ActionSpec()).type == ActionType.NONE) {
                "${index + 1} (${step.label})"
            } else {
                null
            }
        }

    fun toSequence(id: String): CustomSequence = CustomSequence(
        id = id,
        steps = steps,
        action = action,
        rearText = rearText.trim(),
        rearStyle = rearStyle,
    )

    companion object {
        const val MIN_STEPS = 2
        const val MAX_STEPS = 5
        const val MAX_REAR_TEXT = 16
    }
}
