package dev.lobha.remapper.service

import android.content.ContextWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryPairReaderTest {

    private val context = ContextWrapper(null)

    private class Harness {
        var now = 10_000L
        var reads = 0
        var level = 42
        var saver = false

        val reader = BatteryPairReader(
            readBoth = {
                reads++
                level to saver
            },
            clockMs = { now },
        )
    }

    @Test
    fun levelAndSaverShareOneCachedRead() {
        val h = Harness()

        assertEquals(42, h.reader.levelPercent(context))
        assertFalse(h.reader.saverOn(context))
        assertEquals(42 to false, h.reader.pair(context))
        assertEquals(1, h.reads)
    }

    @Test
    fun cacheExpiresAfterWindow() {
        val h = Harness()
        h.reader.pair(context)

        h.now += 1_999
        h.reader.pair(context)
        assertEquals(1, h.reads)

        h.now += 1
        h.level = 41
        assertEquals(41, h.reader.levelPercent(context))
        assertEquals(2, h.reads)
    }

    @Test
    fun invalidateForcesFreshReadWithinWindow() {
        val h = Harness()
        h.reader.pair(context)

        h.saver = true
        assertFalse(h.reader.saverOn(context)) // still the cached pair

        h.reader.invalidate()
        assertTrue(h.reader.saverOn(context))
        assertEquals(2, h.reads)
    }

    @Test
    fun pairStaysCoherentAcrossAccessors() {
        val h = Harness().apply {
            level = 7
            saver = true
        }

        assertEquals(7, h.reader.levelPercent(context))
        assertTrue(h.reader.saverOn(context))
        assertEquals(7 to true, h.reader.pair(context))
        assertEquals(1, h.reads)
    }
}
