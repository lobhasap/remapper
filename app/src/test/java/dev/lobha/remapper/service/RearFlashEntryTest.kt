package dev.lobha.remapper.service

import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.RearTextStyle
import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RearFlashEntryTest {

    private class Harness(
        var supportedValue: Boolean = true,
        var nowMinutesValue: Int = 600,
    ) {
        var supportedCalls = 0
        var renderCalls = 0
        val played = mutableListOf<Pair<List<List<RearCell>>, RearPlayMode>>()
        val logs = mutableListOf<String>()

        /** Fake rasterizer: a 25x25 grid with a single lit cell per row. */
        val rendered: List<List<Float>> = List(REAR_MATRIX_SIZE) { y ->
            List(REAR_MATRIX_SIZE) { x -> if (x == y) 1f else 0f }
        }

        val entry = RearFlashEntry(
            supportedPort = {
                supportedCalls++
                supportedValue
            },
            nowMinutes = { nowMinutesValue },
            renderText = {
                renderCalls++
                rendered
            },
            play = { frames, mode -> played += frames to mode },
            log = { logs += it },
        )

        fun snapshot(
            rearOn: Boolean = true,
            batteryGuard: Boolean = false,
            level: Int = 100,
            saver: Boolean = false,
            scheduleOn: Boolean = false,
            start: Int = 600,
            end: Int = 660,
        ) = GuardSignals(
            settings = Settings.defaults().copy(
                rearMatrixDisplay = rearOn,
                batteryGuard = batteryGuard,
                batteryGuardPercent = 20,
                batteryGuardSaver = true,
                rearScheduleEnabled = scheduleOn,
                rearStartMinutes = start,
                rearEndMinutes = end,
            ),
            locked = false,
            levelPercent = level,
            saverOn = saver,
        )
    }

    private fun seq(rearText: String = "", style: RearTextStyle = RearTextStyle.STATIC) =
        CustomSequence(
            id = "s1",
            steps = listOf(Trigger.GESTURE_CHOP, Trigger.GESTURE_TWIST),
            action = ActionSpec(),
            rearText = rearText,
            rearStyle = style,
        )

    @Test
    fun unsupportedDevicePlaysNothingAndProbesOnce() {
        val h = Harness(supportedValue = false)

        h.entry.onTrigger(TriggerIdentity.Fired(Trigger.GESTURE_CHOP), h.snapshot())
        h.entry.preview()
        h.entry.showCustom(seq(), h.snapshot())

        assertTrue(h.played.isEmpty())
        assertEquals(1, h.supportedCalls)
    }

    @Test
    fun nonFiredIdentityIsIgnoredBeforeSupportProbe() {
        val h = Harness()

        h.entry.onTrigger(TriggerIdentity.CameraShutter, h.snapshot())

        assertTrue(h.played.isEmpty())
        assertEquals(0, h.supportedCalls)
    }

    @Test
    fun allowedSnapshotPlaysTriggerFramesAutomatically() {
        val h = Harness()

        h.entry.onTrigger(TriggerIdentity.Fired(Trigger.GESTURE_TWIST), h.snapshot())

        assertEquals(
            listOf(RearAnimations.framesFor(Trigger.GESTURE_TWIST) to RearPlayMode.AUTOMATIC),
            h.played,
        )
    }

    @Test
    fun toggleOffBlocksEntry() {
        val h = Harness()

        h.entry.onTrigger(TriggerIdentity.Fired(Trigger.KEY_SINGLE), h.snapshot(rearOn = false))

        assertTrue(h.played.isEmpty())
        assertEquals(1, h.logs.size)
    }

    @Test
    fun batteryGuardBlocksEntry() {
        val h = Harness()

        h.entry.onTrigger(
            TriggerIdentity.Fired(Trigger.KEY_SINGLE),
            h.snapshot(batteryGuard = true, level = 10),
        )

        assertTrue(h.played.isEmpty())
    }

    @Test
    fun outsideScheduleBlocksEntry() {
        val h = Harness(nowMinutesValue = 700)

        h.entry.onTrigger(
            TriggerIdentity.Fired(Trigger.KEY_SINGLE),
            h.snapshot(scheduleOn = true, start = 600, end = 660),
        )

        assertTrue(h.played.isEmpty())
    }

    @Test
    fun insideSchedulePlaysEntry() {
        val h = Harness(nowMinutesValue = 630)

        h.entry.onTrigger(
            TriggerIdentity.Fired(Trigger.KEY_SINGLE),
            h.snapshot(scheduleOn = true, start = 600, end = 660),
        )

        assertEquals(1, h.played.size)
    }

    @Test
    fun missingSnapshotPlaysWithoutEntryGate() {
        // Practice path: no event snapshot; the player's live gate decides.
        val h = Harness(nowMinutesValue = 700)

        h.entry.onTrigger(TriggerIdentity.Fired(Trigger.KEY_SINGLE), null)

        assertEquals(1, h.played.size)
    }

    @Test
    fun previewPlaysDoublePressFramesRegardlessOfGate() {
        val h = Harness(nowMinutesValue = 700)

        h.entry.preview()

        assertEquals(
            listOf(RearAnimations.framesFor(Trigger.KEY_DOUBLE) to RearPlayMode.PREVIEW),
            h.played,
        )
    }

    @Test
    fun blankCustomTextFallsBackToDoublePressFrames() {
        val h = Harness()

        h.entry.showCustom(seq(rearText = "  "), h.snapshot())

        assertEquals(
            listOf(RearAnimations.framesFor(Trigger.KEY_DOUBLE) to RearPlayMode.AUTOMATIC),
            h.played,
        )
        assertEquals(0, h.renderCalls)
    }

    @Test
    fun customTextPlaysRasterizedFrames() {
        val h = Harness()

        h.entry.showCustom(seq(rearText = "HI", style = RearTextStyle.BLINK), h.snapshot())

        assertEquals(
            listOf(
                RearAnimations.customTextFrames(RearTextStyle.BLINK, h.rendered) to
                    RearPlayMode.AUTOMATIC,
            ),
            h.played,
        )
        assertEquals(1, h.renderCalls)
    }

    @Test
    fun blockedCustomEntryDoesNotRasterize() {
        val h = Harness()

        h.entry.showCustom(seq(rearText = "HI"), h.snapshot(rearOn = false))

        assertTrue(h.played.isEmpty())
        assertEquals(0, h.renderCalls)
    }
}
