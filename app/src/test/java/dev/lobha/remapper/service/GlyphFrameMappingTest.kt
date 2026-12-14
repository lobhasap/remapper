package dev.lobha.remapper.service

import org.junit.Assert.assertEquals
import org.junit.Test

class GlyphFrameMappingTest {

    private fun cell(x: Int, y: Int, intensity: Float) = RearCell(x, y, intensity)

    @Test
    fun selectionPrecedenceMatrixThenKnownSegmentThenBrand() {
        // Any positive matrix length wins (25 on Phone (3), 13 on (4a) Pro).
        assertEquals(
            GlyphPanelKind.MATRIX,
            selectGlyphPanelKind(matrixLength = 25, knownSegment = true, nothingBrand = true),
        )
        assertEquals(
            GlyphPanelKind.MATRIX,
            selectGlyphPanelKind(matrixLength = 13, knownSegment = false, nothingBrand = false),
        )
        assertEquals(
            GlyphPanelKind.SEGMENT,
            selectGlyphPanelKind(matrixLength = 0, knownSegment = true, nothingBrand = false),
        )
        assertEquals(
            GlyphPanelKind.SEGMENT,
            selectGlyphPanelKind(matrixLength = 0, knownSegment = false, nothingBrand = true),
        )
        assertEquals(
            GlyphPanelKind.NONE,
            selectGlyphPanelKind(matrixLength = 0, knownSegment = false, nothingBrand = false),
        )
        assertEquals(
            GlyphPanelKind.NONE,
            selectGlyphPanelKind(matrixLength = -1, knownSegment = false, nothingBrand = false),
        )
    }

    @Test
    fun downsampleAtSourceSizeIsIdentity() {
        val frame = listOf(cell(0, 0, 0.5f), cell(24, 24, 1f), cell(7, 3, 0.25f))

        assertEquals(frame, GlyphFrameMapping.downsample(frame, targetLength = 25))
        assertEquals(frame, GlyphFrameMapping.downsample(frame, targetLength = 0))
    }

    @Test
    fun downsample25To13KeepsBlockMaximum() {
        // x=0 -> 0, x=1 -> 0 (1*13/25=0), x=2 -> 1 (2*13/25=1), x=24 -> 12.
        val frame = listOf(
            cell(0, 0, 0.5f),
            cell(1, 0, 1f),
            cell(2, 0, 0.25f),
            cell(24, 24, 0.75f),
        )

        val out = GlyphFrameMapping.downsample(frame, targetLength = 13)

        assertEquals(
            listOf(
                cell(0, 0, 1f),
                cell(1, 0, 0.25f),
                cell(12, 12, 0.75f),
            ),
            out,
        )
    }

    @Test
    fun downsampleDropsOutOfRangeCells() {
        val frame = listOf(
            cell(-1, 0, 1f),
            cell(25, 0, 1f),
            cell(0, 25, 1f),
            cell(3, 3, 0.5f),
        )

        assertEquals(
            listOf(cell(1, 1, 0.5f)),
            GlyphFrameMapping.downsample(frame, targetLength = 13),
        )
    }

    @Test
    fun downsampleEmptyFrameStaysEmpty() {
        assertEquals(
            emptyList<RearCell>(),
            GlyphFrameMapping.downsample(emptyList(), targetLength = 13),
        )
    }
}
