package dev.lobha.remapper.ui

import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixDisplayTest {

    private fun pattern(trigger: Trigger) =
        dotPatternFor(TriggerIdentity.Fired(trigger))

    @Test
    fun keyPressPatternsGrowWithPressCount() {
        assertEquals(listOf(3 to 2), pattern(Trigger.KEY_SINGLE))
        assertEquals(2, pattern(Trigger.KEY_DOUBLE).size)
        assertEquals(3, pattern(Trigger.KEY_TRIPLE).size)
        val long = pattern(Trigger.KEY_LONG)
        assertEquals(5, long.size)
        assertTrue(long.all { it.second == 2 })
    }

    @Test
    fun gesturePatternsAreDistinctShapes() {
        val chop = pattern(Trigger.GESTURE_CHOP)
        val twist = pattern(Trigger.GESTURE_TWIST)
        val flip = pattern(Trigger.GESTURE_FLIP)
        assertTrue(chop.toSet() != twist.toSet())
        assertTrue(twist.toSet() != flip.toSet())
        assertTrue(chop.toSet() != flip.toSet())
        // Chop is a diagonal, flip a vertical column with a wide foot.
        assertEquals(5, chop.map { it.first }.distinct().size)
        assertEquals(4, flip.count { it.first == 3 && it.second < 4 })
    }

    @Test
    fun allPatternsStayInsideGridAndAreUnique() {
        for (trigger in Trigger.entries) {
            val cells = pattern(trigger)
            assertTrue("$trigger non-empty", cells.isNotEmpty())
            assertEquals("$trigger unique", cells.size, cells.toSet().size)
            assertTrue(
                "$trigger in bounds",
                cells.all { (c, r) -> c in 0 until MATRIX_COLS && r in 0 until MATRIX_ROWS },
            )
        }
    }

    @Test
    fun cameraShutterAndNoEventLightNothing() {
        assertTrue(dotPatternFor(TriggerIdentity.CameraShutter).isEmpty())
        assertTrue(dotPatternFor(null).isEmpty())
    }
}
