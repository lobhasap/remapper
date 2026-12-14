package dev.lobha.remapper.service

import dev.lobha.remapper.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentForegroundVerdictsTest {

    private class Harness(
        var armed: Boolean = true,
        var settings: Settings = Settings.defaults().copy(
            paymentGuard = true,
            paymentGuardApps = setOf("com.bank"),
        ),
    ) {
        var settingsReads = 0
        val verdicts = PaymentForegroundVerdicts(
            paymentGuardArmed = { armed },
            settings = {
                settingsReads++
                settings
            },
            ownPackage = { "dev.lobha.remapper" },
        )
    }

    @Test
    fun disarmedGuardNeverReadsSettings() {
        val h = Harness(armed = false)

        assertFalse(h.verdicts.shouldPause("com.bank"))
        assertEquals(0, h.settingsReads)
    }

    @Test
    fun armedGuardPausesForWatchedAppWithOneSettingsRead() {
        val h = Harness()

        assertTrue(h.verdicts.shouldPause("com.bank"))
        assertEquals(1, h.settingsReads)
    }

    @Test
    fun armedGuardIgnoresOwnUnwatchedAndNullPackages() {
        val h = Harness()

        assertFalse(h.verdicts.shouldPause("dev.lobha.remapper"))
        assertFalse(h.verdicts.shouldPause("com.launcher"))
        assertFalse(h.verdicts.shouldPause(null))
    }

    @Test
    fun toggleOffInSnapshotAlsoDisarms() {
        // Armed cheap-read says on, but the snapshot toggle is off:
        // the policy layer still refuses (defense in depth, one read).
        val h = Harness(
            settings = Settings.defaults().copy(
                paymentGuard = false,
                paymentGuardApps = setOf("com.bank"),
            ),
        )

        assertFalse(h.verdicts.shouldPause("com.bank"))
        assertEquals(1, h.settingsReads)
    }

    @Test
    fun hasLeftMirrorsPaymentGuardPolicy() {
        val h = Harness()
        val settings = h.settings

        assertTrue(h.verdicts.hasLeft(settings, "com.launcher"))
        assertFalse(h.verdicts.hasLeft(settings, "com.bank"))
        assertFalse(h.verdicts.hasLeft(settings, "com.android.systemui"))
        assertFalse(h.verdicts.hasLeft(settings, "dev.lobha.remapper"))
        assertFalse(h.verdicts.hasLeft(settings, null))
    }
}
