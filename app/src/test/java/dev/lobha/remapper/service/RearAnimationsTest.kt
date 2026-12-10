package dev.lobha.remapper.service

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
}
