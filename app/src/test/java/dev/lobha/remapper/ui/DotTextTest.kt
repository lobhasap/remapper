package dev.lobha.remapper.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DotTextTest {

    @Test
    fun wordmarkLettersAreFiveRowDotGlyphs() {
        for (ch in "remap") {
            val glyph = dotGlyphFor(ch)
            assertEquals("rows for $ch", 5, glyph.size)
            assertTrue("widths consistent for $ch", glyph.all { it.length == glyph.first().length })
            assertTrue("has lit dots for $ch", glyph.any { row -> row.contains('1') })
            assertTrue("only 0/1 for $ch", glyph.all { row -> row.all { it == '0' || it == '1' } })
        }
        assertEquals(5, dotGlyphFor('m').first().length)
        assertEquals(3, dotGlyphFor('r').first().length)
    }

    @Test
    fun dotTextUnitsCountsGlyphsPlusGaps() {
        assertEquals(33, dotTextUnits("remapper"))
        assertEquals(11, dotTextUnits("250"))
        assertEquals(0, dotTextUnits(""))
        assertEquals(3, dotTextUnits(" "))
    }

    @Test
    fun uppercaseGlyphsAreDistinctAndSized() {
        assertEquals(5, dotGlyphFor('M').first().length)
        assertEquals(3, dotGlyphFor('R').first().length)
        assertEquals(3, dotGlyphFor('E').first().length)
        assertEquals(3, dotGlyphFor('A').first().length)
        assertEquals(3, dotGlyphFor('P').first().length)
        assertTrue(dotGlyphFor('R') != dotGlyphFor('r'))
        assertEquals(33, dotTextUnits("remapper".uppercase()))
    }
}
