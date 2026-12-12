package dev.lobha.remapper.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlyphConnectStateTest {

    @Test
    fun firstEnqueueStartsInitSecondQueuesWithoutRestarting() {
        val state = GlyphConnectState()
        val calls = mutableListOf<String>()

        assertTrue(state.enqueue { calls += "a" })
        assertFalse(state.enqueue { calls += "b" })
        assertTrue(calls.isEmpty())

        state.onConnectedSuccess()

        assertEquals(listOf("a", "b"), calls)
    }

    @Test
    fun enqueueWhileConnectedRunsImmediatelyWithoutInit() {
        val state = GlyphConnectState()
        val calls = mutableListOf<String>()
        state.enqueue { calls += "first" }
        state.onConnectedSuccess()
        calls.clear()

        assertFalse(state.enqueue { calls += "again" })
        assertEquals(listOf("again"), calls)
    }

    @Test
    fun failureClearsPendingAndAllowsRetry() {
        val state = GlyphConnectState()
        val calls = mutableListOf<String>()

        assertTrue(state.enqueue { calls += "a" })
        state.onFailure()
        assertTrue(calls.isEmpty())

        // Next connect retries init instead of wedging on the dead attempt.
        assertTrue(state.enqueue { calls += "retry" })
        state.onConnectedSuccess()
        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun disconnectAfterSuccessRequiresFreshInit() {
        val state = GlyphConnectState()
        val calls = mutableListOf<String>()
        state.enqueue { calls += "a" }
        state.onConnectedSuccess()

        state.onFailure()

        assertTrue(state.enqueue { calls += "b" })
        assertEquals(listOf("a"), calls)
        state.onConnectedSuccess()
        assertEquals(listOf("a", "b"), calls)
    }

    @Test
    fun callbacksAfterFailureAreNotCalledOnLaterSuccess() {
        val state = GlyphConnectState()
        val calls = mutableListOf<String>()

        state.enqueue { calls += "stale" }
        state.onFailure()
        assertTrue(state.enqueue { calls += "fresh" })
        state.onConnectedSuccess()

        assertEquals(listOf("fresh"), calls)
    }
}
