package dev.lobha.remapper.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundKeyResolverTest {

    private fun resolver(bound: Boolean, onList: Boolean, paused: Boolean) = BoundKeyResolver(
        boundInstance = { bound },
        onList = { onList },
        pausedForPayment = { paused },
    )

    @Test
    fun snapshotComposesAllThreeSignals() {
        assertEquals(
            BoundKeyState(bound = true, onList = false, pausedForPayment = true),
            resolver(bound = true, onList = false, paused = true).snapshot(),
        )
        assertEquals(
            BoundKeyState(bound = false, onList = true, pausedForPayment = false),
            resolver(bound = false, onList = true, paused = false).snapshot(),
        )
    }

    @Test
    fun keyActionsAvailableFollowsBoundInstanceOnly() {
        assertTrue(resolver(bound = true, onList = false, paused = true).keyActionsAvailable())
        assertTrue(resolver(bound = true, onList = true, paused = false).keyActionsAvailable())
        assertFalse(resolver(bound = false, onList = true, paused = false).keyActionsAvailable())
        assertFalse(resolver(bound = false, onList = false, paused = true).keyActionsAvailable())
    }

    @Test
    fun tileFacePrecedenceOnListThenPausedThenOff() {
        assertEquals(
            BoundKeyTileFace.ACTIVE,
            boundKeyTileFace(BoundKeyState(bound = false, onList = true, pausedForPayment = true)),
        )
        assertEquals(
            BoundKeyTileFace.ACTIVE,
            boundKeyTileFace(BoundKeyState(bound = true, onList = true, pausedForPayment = false)),
        )
        assertEquals(
            BoundKeyTileFace.PAUSED,
            boundKeyTileFace(BoundKeyState(bound = false, onList = false, pausedForPayment = true)),
        )
        assertEquals(
            BoundKeyTileFace.OFF,
            boundKeyTileFace(BoundKeyState(bound = false, onList = false, pausedForPayment = false)),
        )
    }

    @Test
    fun tileFaceThroughResolverMatchesSnapshotMapping() {
        assertEquals(
            BoundKeyTileFace.PAUSED,
            resolver(bound = false, onList = false, paused = true).tileFace(),
        )
        assertEquals(
            BoundKeyTileFace.ACTIVE,
            resolver(bound = true, onList = true, paused = true).tileFace(),
        )
    }
}
