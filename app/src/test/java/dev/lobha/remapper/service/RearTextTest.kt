package dev.lobha.remapper.service

import dev.lobha.remapper.RearTextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RearTextTest {

    private fun markerSource(
        length: Int = 13,
        width: Int = 30,
        markerX: Int,
        markerY: Int = 6,
    ): List<List<Float>> = List(length) { y ->
        List(width) { x -> if (y == markerY && x == markerX) 1f else 0f }
    }

    @Test
    fun rasterMetricsKeepPhone3ReferenceValues() {
        val metrics = RearTextRasterMetrics.forPanelLength(25)

        assertEquals(25, metrics.panelLength)
        assertEquals(25, metrics.height)
        assertEquals(14f, metrics.textSize, 0.001f)
        assertEquals(18f, metrics.baseline, 0.001f)
        assertEquals(4, metrics.horizontalPadding)
        assertEquals(2f, metrics.textX, 0.001f)
    }

    @Test
    fun rasterMetricsScaleToSmallerPanelsAndFallback() {
        val metrics = RearTextRasterMetrics.forPanelLength(13)

        assertEquals(13, metrics.panelLength)
        assertEquals(13, metrics.height)
        assertEquals(7.28f, metrics.textSize, 0.01f)
        assertEquals(9.36f, metrics.baseline, 0.01f)
        assertEquals(2, metrics.horizontalPadding)
        assertEquals(25, RearTextRasterMetrics.forPanelLength(0).panelLength)
    }

    @Test
    fun directionFollowsFirstStrongCharacter() {
        assertEquals(RearTextDirection.LTR, rearTextDirection(""))
        assertEquals(RearTextDirection.LTR, rearTextDirection("123"))
        assertEquals(RearTextDirection.LTR, rearTextDirection("HELLO"))
        assertEquals(RearTextDirection.LTR, rearTextDirection("abc \u0645\u0631\u062D\u0628\u0627"))

        assertEquals(RearTextDirection.RTL, rearTextDirection("\u05E9\u05DC\u05D5\u05DD"))
        assertEquals(RearTextDirection.RTL, rearTextDirection("\u0645\u0631\u062D\u0628\u0627"))
        assertEquals(RearTextDirection.RTL, rearTextDirection("123 \u0645\u0631\u062D\u0628\u0627"))
    }

    @Test
    fun smallerPanelFramesStayInBoundsAndClipCorners() {
        val source = List(13) { y ->
            List(13) { x -> if ((y == 6 && x == 6) || (y == 0 && x == 0)) 1f else 0f }
        }

        val frames = RearTextFrames.frames(RearTextStyle.STATIC, source, panelLength = 13)

        assertTrue(frames.all { frame -> frame.all { it.x in 0 until 13 && it.y in 0 until 13 } })
        assertTrue(frames.first().any { it.x == 6 && it.y == 6 })
        assertTrue(frames.first().none { it.x == 0 && it.y == 0 })
    }

    @Test
    fun rtlScrollStartsAtRightEdge() {
        val frames = RearTextFrames.frames(
            RearTextStyle.SCROLL,
            markerSource(markerX = 29),
            panelLength = 13,
            direction = RearTextDirection.RTL,
        )

        assertTrue("RTL start marker visible first", frames.first().any { it.x == 12 && it.y == 6 })
        assertTrue("RTL start marker gone by end", frames.last().none { it.y == 6 })
    }

    @Test
    fun rtlRevealStartsFromRight() {
        val rightMarker = RearTextFrames.frames(
            RearTextStyle.REVEAL,
            markerSource(width = 13, markerX = 12),
            panelLength = 13,
            direction = RearTextDirection.RTL,
        )
        val leftMarker = RearTextFrames.frames(
            RearTextStyle.REVEAL,
            markerSource(width = 13, markerX = 0),
            panelLength = 13,
            direction = RearTextDirection.RTL,
        )

        assertTrue(rightMarker.first().any { it.x == 12 && it.y == 6 })
        assertTrue(leftMarker.first().none { it.x == 0 && it.y == 6 })
        assertTrue(leftMarker.last().any { it.x == 0 && it.y == 6 })
    }

    @Test
    fun ltrRevealStillStartsFromLeft() {
        val frames = RearTextFrames.frames(
            RearTextStyle.REVEAL,
            markerSource(width = 13, markerX = 12),
            panelLength = 13,
            direction = RearTextDirection.LTR,
        )

        assertFalse(frames.first().any { it.x == 12 && it.y == 6 })
        assertTrue(frames.last().any { it.x == 12 && it.y == 6 })
    }

    @Test
    fun invalidPanelLengthFallsBackTo25() {
        val frames = RearTextFrames.frames(
            RearTextStyle.STATIC,
            markerSource(length = 25, width = 25, markerX = 12, markerY = 12),
            panelLength = 0,
        )

        assertTrue(frames.first().any { it.x == 12 && it.y == 12 })
    }
}
