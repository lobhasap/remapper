package dev.lobha.remapper.ui

import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerTest {

    private val groups = listOf(
        PickerGroup(
            "Quick",
            listOf(ActionType.TORCH, ActionType.CAMERA, ActionType.SCREENSHOT),
        ),
        PickerGroup(
            "Media",
            listOf(ActionType.PLAY_PAUSE, ActionType.NEXT_TRACK),
        ),
    )

    @Test
    fun blankQueryKeepsEveryGroupWithHeaders() {
        val entries = pickerEntries(groups, "", { it.label })

        assertTrue(entries.first() is PickerEntry.Header)
        assertEquals("Quick", (entries.first() as PickerEntry.Header).title)
        assertEquals(3 + 1 + 2 + 1, entries.size)
    }

    @Test
    fun filtersCaseInsensitively() {
        val entries = pickerEntries(groups, "FLASH", { it.label })

        assertTrue(entries.contains(PickerEntry.Item(ActionType.TORCH)))
        assertTrue(entries.contains(PickerEntry.Header("Quick")))
        assertTrue(!entries.contains(PickerEntry.Item(ActionType.CAMERA)))
    }

    @Test
    fun dropsGroupsWithoutMatches() {
        val entries = pickerEntries(groups, "track", { it.label })

        assertTrue(entries.contains(PickerEntry.Header("Media")))
        assertTrue(!entries.contains(PickerEntry.Header("Quick")))
        assertTrue(entries.contains(PickerEntry.Item(ActionType.NEXT_TRACK)))
    }

    @Test
    fun noMatchesMeansNoRows() {
        assertTrue(pickerEntries(groups, "zzz", { it.label }).isEmpty())
    }

    @Test
    fun emptyGroupsAreAlwaysDropped() {
        val entries = pickerEntries(
            listOf(PickerGroup("Empty", emptyList<ActionType>()), groups[0]),
            "",
            { it.label },
        )

        assertTrue(!entries.contains(PickerEntry.Header("Empty")))
        assertTrue(entries.contains(PickerEntry.Header("Quick")))
    }

    @Test
    fun preservesGroupAndItemOrder() {
        val entries = pickerEntries(groups, "", { it.label })
            .filterIsInstance<PickerEntry.Item<ActionType>>()
            .map { it.value }

        assertEquals(
            listOf(
                ActionType.TORCH,
                ActionType.CAMERA,
                ActionType.SCREENSHOT,
                ActionType.PLAY_PAUSE,
                ActionType.NEXT_TRACK,
            ),
            entries,
        )
    }

    @Test
    fun headerlessGroupRendersNoHeader() {
        val entries = pickerEntries(
            listOf(PickerGroup(null, listOf(Trigger.KEY_SINGLE))),
            "",
            { it.label },
        )

        assertEquals(listOf(PickerEntry.Item(Trigger.KEY_SINGLE)), entries)
    }
}
