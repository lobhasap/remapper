package dev.lobha.remapper.ui

import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.RearTextStyle
import dev.lobha.remapper.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SequenceDraftTest {

    @Test
    fun openNewResetsToDefaults() {
        val draft = SequenceDraft()
        draft.addStep(Trigger.KEY_DOUBLE)
        draft.updateAction(ActionSpec(ActionType.TORCH))
        draft.updateRearText("HI")
        draft.updateRearStyle(RearTextStyle.SCROLL)

        draft.openNew()

        assertTrue(draft.steps.isEmpty())
        assertEquals(ActionSpec(), draft.action)
        assertEquals("", draft.rearText)
        assertEquals(RearTextStyle.STATIC, draft.rearStyle)
        assertFalse(draft.canSave)
    }

    @Test
    fun openExistingCopiesFields() {
        val existing = CustomSequence(
            id = "seq-1",
            steps = listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_TWIST),
            action = ActionSpec(ActionType.CAMERA),
            rearText = "YO",
            rearStyle = RearTextStyle.BLINK,
        )
        val draft = SequenceDraft()
        draft.openExisting(existing)

        assertEquals(existing.steps, draft.steps)
        assertEquals(existing.action, draft.action)
        assertEquals("YO", draft.rearText)
        assertEquals(RearTextStyle.BLINK, draft.rearStyle)
        assertTrue(draft.canSave)
    }

    @Test
    fun addStepCapsAtMaxSteps() {
        val draft = SequenceDraft()
        repeat(SequenceDraft.MAX_STEPS + 2) { draft.addStep(Trigger.KEY_SINGLE) }
        assertEquals(SequenceDraft.MAX_STEPS, draft.steps.size)
        assertFalse(draft.canAddStep)
    }

    @Test
    fun canSaveRequiresAtLeastMinSteps() {
        val draft = SequenceDraft()
        assertFalse(draft.canSave)
        draft.addStep(Trigger.KEY_SINGLE)
        assertFalse(draft.canSave)
        draft.addStep(Trigger.KEY_DOUBLE)
        assertTrue(draft.canSave)
    }

    @Test
    fun removeStepAtRemovesOnlyThatIndex() {
        val draft = SequenceDraft()
        draft.addStep(Trigger.KEY_SINGLE)
        draft.addStep(Trigger.KEY_DOUBLE)
        draft.addStep(Trigger.KEY_TRIPLE)

        draft.removeStepAt(1)

        assertEquals(listOf(Trigger.KEY_SINGLE, Trigger.KEY_TRIPLE), draft.steps)
    }

    @Test
    fun rearTextTruncatesToMaxLength() {
        val draft = SequenceDraft()
        draft.updateRearText("ABCDEFGHIJKLMNOPQRSTUVWXYZ")
        assertEquals(SequenceDraft.MAX_REAR_TEXT, draft.rearText.length)
        assertEquals("ABCDEFGHIJKLMNOP", draft.rearText)
    }

    @Test
    fun doNothingStepLabelsFlagsNoneMappedSteps() {
        val draft = SequenceDraft()
        draft.addStep(Trigger.KEY_SINGLE)
        draft.addStep(Trigger.KEY_DOUBLE)
        draft.addStep(Trigger.GESTURE_CHOP)
        val actions = mapOf(
            Trigger.KEY_SINGLE to ActionSpec(ActionType.TORCH),
            Trigger.KEY_DOUBLE to ActionSpec(ActionType.NONE),
            // GESTURE_CHOP missing from the map defaults to Do nothing.
        )

        assertEquals(
            listOf("2 (${Trigger.KEY_DOUBLE.label})", "3 (${Trigger.GESTURE_CHOP.label})"),
            draft.doNothingStepLabels(actions),
        )
    }

    @Test
    fun toSequenceTrimsRearTextAndCarriesFields() {
        val draft = SequenceDraft()
        draft.addStep(Trigger.GESTURE_CHOP)
        draft.addStep(Trigger.GESTURE_TWIST)
        draft.updateAction(ActionSpec(ActionType.CAMERA))
        draft.updateRearText("  HI  ")
        draft.updateRearStyle(RearTextStyle.REVEAL)

        val seq = draft.toSequence("id-9")

        assertEquals("id-9", seq.id)
        assertEquals(listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_TWIST), seq.steps)
        assertEquals(ActionSpec(ActionType.CAMERA), seq.action)
        assertEquals("HI", seq.rearText)
        assertEquals(RearTextStyle.REVEAL, seq.rearStyle)
        assertEquals(2000, seq.windowMs)
    }
}
