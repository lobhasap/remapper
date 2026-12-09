package dev.lobha.remapper.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandMarkTest {

    @Test
    fun brandMarkIsFourBarSquaresAndTwoPressSquares() {
        val squares = brandSquares()

        assertEquals(6, squares.size)
        val bar = squares.filter { it.role == BrandSquareRole.Bar }
        val press = squares.filter { it.role == BrandSquareRole.Press }
        assertEquals(4, bar.size)
        assertEquals(2, press.size)
        assertTrue(bar.all { it.centerX == 38f })
        assertTrue(press.all { it.centerX == 64f })
        assertEquals(listOf(28f, 44f, 60f, 76f), bar.map { it.centerY })
        assertEquals(listOf(44f, 60f), press.map { it.centerY })
    }

    @Test
    fun brandSquaresAreSharpT2Squares() {
        val squares = brandSquares()

        assertTrue(squares.all { it.size == 13f })
        assertTrue(squares.all { it.cornerRadius == 1.5f })
    }
}
