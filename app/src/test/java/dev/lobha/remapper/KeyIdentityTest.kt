package dev.lobha.remapper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyIdentityTest {

    private var now = 1_000_000L
    private val store = FakeKeyValueStore()
    private val identity = KeyIdentity(store) { now }

    @Test
    fun defaultsMatchUnlearnedKey() {
        assertEquals(250, identity.scanCode)
        assertEquals(0, identity.deviceId)
        assertFalse(identity.isLearning)
        assertNull(identity.learningRemainingMs())
        // Nothing-family default applies, but nothing was ever captured.
        assertFalse(identity.isLearned)
    }

    @Test
    fun nonNothingDefaultIsUnlearnedZero() {
        val foreign = KeyIdentity(store, 0) { now }

        assertEquals(0, foreign.scanCode)
        assertFalse(foreign.isLearned)
    }

    @Test
    fun learnedKeyFlipsIsLearned() {
        val foreign = KeyIdentity(store, 0) { now }

        foreign.onLearned(scanCode = 253, deviceId = 4)

        assertTrue(foreign.isLearned)
        assertEquals(253, foreign.scanCode)
    }

    @Test
    fun legacyStoredScanCodeCountsAsLearned() {
        // Pre-identity installs stored scan_code directly; presence of
        // the stored value is the learned signal, whatever the default.
        store.put("scan_code", 250)
        val foreign = KeyIdentity(store, 0) { now }

        assertTrue(foreign.isLearned)
        assertEquals(250, foreign.scanCode)
    }

    @Test
    fun learnedKeyPersistsAcrossInstances() {
        identity.onLearned(scanCode = 253, deviceId = 9)

        val reopened = KeyIdentity(store) { now }
        assertEquals(253, reopened.scanCode)
        assertEquals(9, reopened.deviceId)
        assertFalse(reopened.isLearning)
    }

    @Test
    fun learningWindowExpiresAtTwentySeconds() {
        identity.startLearning()
        assertTrue(identity.isLearning)
        assertEquals(20_000L, identity.learningRemainingMs())

        now += 19_999
        assertTrue(identity.isLearning)
        assertEquals(1L, identity.learningRemainingMs())

        now += 1
        assertFalse(identity.isLearning)
        assertNull(identity.learningRemainingMs())
    }

    @Test
    fun rearmingRestartsTheWindow() {
        identity.startLearning()
        now += 15_000
        identity.startLearning()

        now += 15_000
        assertTrue(identity.isLearning)
        assertEquals(5_000L, identity.learningRemainingMs())
    }

    @Test
    fun onLearnedEndsLearningAndPersists() {
        identity.startLearning()
        now += 3_000

        identity.onLearned(scanCode = 260, deviceId = 4)

        assertFalse(identity.isLearning)
        assertNull(identity.learningRemainingMs())
        assertEquals(260, identity.scanCode)
        assertEquals(4, identity.deviceId)
    }

    @Test
    fun legacyArmedFlagWithoutTimestampIsExpired() {
        // Pre-identity installs could hold learning=true with no
        // learning_at stamp (0): at any realistic clock that is long
        // past the window, so the verdict must be not-learning.
        store.put("learning", true)
        store.put("learning_at", 0L)

        assertFalse(identity.isLearning)
        assertNull(identity.learningRemainingMs())
    }

    @Test
    fun expiredWindowStaysExpiredAcrossInstances() {
        identity.startLearning()
        now += 25_000

        val reopened = KeyIdentity(store) { now }
        assertFalse(reopened.isLearning)
        assertNull(reopened.learningRemainingMs())
    }
}
