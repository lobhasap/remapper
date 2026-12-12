package dev.lobha.remapper.service

import dev.lobha.remapper.RearTextStyle
import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RearAnimationsTest {

    @Test
    fun everyTriggerHasTwelveFramesInBounds() {
        for (trigger in Trigger.entries) {
            val frames = RearAnimations.framesFor(trigger)
            assertEquals("$trigger frame count", REAR_FRAME_COUNT, frames.size)
            for (frame in frames) {
                assertTrue(
                    "$trigger cells in bounds",
                    frame.all { it.x in 0 until REAR_MATRIX_SIZE && it.y in 0 until REAR_MATRIX_SIZE },
                )
                assertTrue(
                    "$trigger intensities in range",
                    frame.all { it.intensity in 0f..1f },
                )
                assertEquals("$trigger unique cells", frame.size, frame.map { it.x to it.y }.toSet().size)
            }
        }
    }

    @Test
    fun singleGhostCountsInOnSecondBeat() {
        val frames = RearAnimations.framesFor(Trigger.KEY_SINGLE)
        val earlyMaxX = frames.first().maxOf { it.x }
        val lateMaxX = frames.last().maxOf { it.x }
        assertTrue("ghost absent early (maxX=$earlyMaxX)", earlyMaxX <= 12)
        assertTrue("ghost present late (maxX=$lateMaxX)", lateMaxX >= 14)
    }

    @Test
    fun doubleAndTripleCountUp() {
        val double = RearAnimations.framesFor(Trigger.KEY_DOUBLE)
        assertTrue("double second dot absent early", double.first().none { it.x >= 14 && it.intensity > 0.5f })
        assertTrue("double second dot present late", double.last().any { it.x >= 14 && it.intensity > 0.5f })

        val triple = RearAnimations.framesFor(Trigger.KEY_TRIPLE)
        assertTrue("triple third dot present late", triple.last().any { it.x >= 17 && it.intensity > 0.5f })
    }

    @Test
    fun longStartsEmptyThenCountsIn() {
        val frames = RearAnimations.framesFor(Trigger.KEY_LONG)
        assertTrue("long frame 0 empty", frames.first().isEmpty())
        assertTrue("long last frame counted in", frames.last().size >= 12)
    }

    @Test
    fun chopBoltHasGhostCopiesToTheRight() {
        val frames = RearAnimations.framesFor(Trigger.GESTURE_CHOP)
        assertTrue("bolt cells present", frames.all { it.isNotEmpty() })
        assertTrue("ghost bolt cells beyond x=18", frames.first().any { it.x > 18 })
    }

    @Test
    fun twistDrawOnGrows() {
        val frames = RearAnimations.framesFor(Trigger.GESTURE_TWIST)
        assertTrue(
            "draw-on grows: ${frames.first().size} -> ${frames.last().size}",
            frames.last().size > frames.first().size,
        )
    }

    @Test
    fun flipFillsTopDown() {
        val frames = RearAnimations.framesFor(Trigger.GESTURE_FLIP)
        fun maxIntensity(frame: List<RearCell>, yRange: IntRange) =
            frame.filter { it.y in yRange }.maxOfOrNull { it.intensity } ?: 0f

        val mid = frames[5]
        val top = maxIntensity(mid, 4..9)
        val bottom = maxIntensity(mid, 15..24)
        assertTrue("top leads mid-animation (top=$top bottom=$bottom)", top > bottom + 0.3f)
    }

    @Test
    fun rearBatteryAllowedLinksToggleLimitAndSaver() {
        val base = Settings.defaults()
        val on = base.copy(rearMatrixDisplay = true)
        val guarded = on.copy(batteryGuard = true, batteryGuardPercent = 20)

        // Toggle off always blocks, whatever the battery says.
        assertFalse(rearBatteryAllowed(base.copy(rearMatrixDisplay = false), 100, false))
        // Guard off: low battery and saver never block.
        assertTrue(rearBatteryAllowed(on, 5, true))
        // At the limit blocks; above it (saver off) allows.
        assertFalse(rearBatteryAllowed(guarded, 20, false))
        assertTrue(rearBatteryAllowed(guarded, 21, false))
        // Saver link on blocks in Battery Saver even when charged.
        assertFalse(rearBatteryAllowed(guarded, 90, true))
        // Saver link off: saver alone does not block.
        assertTrue(rearBatteryAllowed(guarded.copy(batteryGuardSaver = false), 90, true))
        // Unknown level never pauses on its own.
        assertTrue(rearBatteryAllowed(guarded, -1, false))
    }

    @Test
    fun rearScheduleAllowedWindows() {
        val base = Settings.defaults()
        // Schedule off: any time allowed.
        assertTrue(rearScheduleAllowed(base.copy(rearScheduleEnabled = false), 0))
        assertTrue(rearScheduleAllowed(base.copy(rearScheduleEnabled = false), 1439))

        val day = base.copy(rearScheduleEnabled = true, rearStartMinutes = 540, rearEndMinutes = 1260)
        assertTrue(rearScheduleAllowed(day, 540))
        assertTrue(rearScheduleAllowed(day, 1259))
        assertFalse(rearScheduleAllowed(day, 539))
        assertFalse(rearScheduleAllowed(day, 1260))

        // Overnight window wraps midnight; end is exclusive.
        val night = base.copy(rearScheduleEnabled = true, rearStartMinutes = 1320, rearEndMinutes = 420)
        assertTrue(rearScheduleAllowed(night, 1320))
        assertTrue(rearScheduleAllowed(night, 0))
        assertTrue(rearScheduleAllowed(night, 419))
        assertFalse(rearScheduleAllowed(night, 420))
        assertFalse(rearScheduleAllowed(night, 720))

        // Equal start/end means always.
        val always = base.copy(rearScheduleEnabled = true, rearStartMinutes = 600, rearEndMinutes = 600)
        assertTrue(rearScheduleAllowed(always, 0))
        assertTrue(rearScheduleAllowed(always, 1439))
    }

    @Test
    fun rearEntryAllowedCombinesToggleBatteryAndSchedule() {
        val base = Settings.defaults()
        val on = base.copy(
            rearMatrixDisplay = true,
            batteryGuard = true,
            batteryGuardPercent = 20,
            batteryGuardSaver = true,
            rearScheduleEnabled = true,
            rearStartMinutes = 540,
            rearEndMinutes = 1260,
        )
        // All gates pass inside the window above the limit.
        assertTrue(rearEntryAllowed(on, levelPercent = 80, saverOn = false, currentMinutes = 600))
        // Toggle off blocks even inside the window with battery to spare.
        assertFalse(
            rearEntryAllowed(
                on.copy(rearMatrixDisplay = false),
                levelPercent = 80, saverOn = false, currentMinutes = 600,
            ),
        )
        // Battery paused blocks even inside the window.
        assertFalse(rearEntryAllowed(on, levelPercent = 10, saverOn = false, currentMinutes = 600))
        assertFalse(rearEntryAllowed(on, levelPercent = 90, saverOn = true, currentMinutes = 600))
        // Outside the daily window blocks even with battery to spare.
        assertFalse(rearEntryAllowed(on, levelPercent = 80, saverOn = false, currentMinutes = 480))
        // Schedule off: time never blocks.
        assertTrue(
            rearEntryAllowed(
                on.copy(rearScheduleEnabled = false),
                levelPercent = 80, saverOn = false, currentMinutes = 480,
            ),
        )
    }

    private fun sourceWith(markerX: Int, width: Int = 30): List<List<Float>> =
        List(REAR_MATRIX_SIZE) { y -> List(width) { x -> if (y == 12 && x == markerX) 1f else 0f } }

    @Test
    fun customTextScrollReachesRightEdge() {
        val frames = RearAnimations.customTextFrames(RearTextStyle.SCROLL, sourceWith(markerX = 29))
        assertTrue("marker scrolled into view at the end", frames.last().any { it.x == 24 && it.y == 12 })
        assertTrue("marker not visible at start", frames.first().none { it.y == 12 && it.intensity > 0.5f })
    }

    @Test
    fun customTextWideStaticFallsBackToScroll() {
        // Over-wide text in a non-scroll style scrolls instead of cropping to
        // the center window: the right-edge marker arrives by the last frame.
        val frames = RearAnimations.customTextFrames(RearTextStyle.STATIC, sourceWith(markerX = 29))
        assertTrue("wide static scrolls: marker hidden at start", frames.first().none { it.y == 12 })
        assertTrue("wide static scrolls: marker reaches right edge", frames.last().any { it.x == 24 && it.y == 12 })
    }

    @Test
    fun customTextBlinkAndReveal() {
        val blink = RearAnimations.customTextFrames(RearTextStyle.BLINK, sourceWith(markerX = 12, width = 25))
        val on = blink.first().first { it.y == 12 && it.x == 12 }
        val off = blink[6].first { it.y == 12 && it.x == 12 }
        assertEquals(1f, on.intensity, 0.001f)
        assertTrue("blink dims second half", off.intensity < 0.2f)

        val reveal = RearAnimations.customTextFrames(RearTextStyle.REVEAL, sourceWith(markerX = 20, width = 25))
        assertTrue("reveal hides late columns early", reveal.first().none { it.x == 20 })
        assertTrue("reveal shows late columns at end", reveal.last().any { it.x == 20 && it.y == 12 })
    }

    @Test
    fun segmentChannelsMapMatrixBands() {
        // Bands are vertical fifths of the 25px grid; dim cells stay dark.
        assertEquals(setOf(0), RearAnimations.segmentChannelsForFrame(listOf(RearCell(2, 12, 1f))))
        assertEquals(setOf(4), RearAnimations.segmentChannelsForFrame(listOf(RearCell(22, 3, 0.9f))))
        assertEquals(
            setOf(0, 4),
            RearAnimations.segmentChannelsForFrame(listOf(RearCell(0, 0, 0.8f), RearCell(24, 24, 1f))),
        )
        assertTrue(RearAnimations.segmentChannelsForFrame(listOf(RearCell(7, 7, 0.2f))).isEmpty())
        assertTrue(RearAnimations.segmentChannelsForFrame(emptyList()).isEmpty())
    }
}
