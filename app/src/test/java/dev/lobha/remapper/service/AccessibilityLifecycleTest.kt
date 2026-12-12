package dev.lobha.remapper.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityLifecycleTest {

    private fun snapshot(
        enabled: Boolean = false,
        paused: Boolean = false,
        guard: Boolean = false,
        keep: Boolean = false,
    ) = LifecycleSnapshot(
        serviceEnabled = enabled,
        pausedForPayment = paused,
        paymentGuard = guard,
        keepAccessibility = keep,
    )

    @Test
    fun pauseOnlyWhenEnabled() {
        assertTrue(AccessibilityLifecycle.shouldAct(LifecycleIntent.PAUSE, snapshot(enabled = true)))
        assertFalse(AccessibilityLifecycle.shouldAct(LifecycleIntent.PAUSE, snapshot(enabled = false)))
        assertFalse(
            AccessibilityLifecycle.shouldAct(
                LifecycleIntent.PAUSE,
                snapshot(enabled = false, paused = true, guard = true),
            ),
        )
    }

    @Test
    fun resumeWhenPausedByRemapperEvenIfGuardToggledOff() {
        // Stranded-pause regression: guard switched off mid-pause must not
        // strand the service — the pause flag alone permits resume.
        assertTrue(
            AccessibilityLifecycle.shouldAct(
                LifecycleIntent.RESUME,
                snapshot(enabled = false, paused = true, guard = false),
            ),
        )
        assertTrue(
            AccessibilityLifecycle.shouldAct(
                LifecycleIntent.RESUME,
                snapshot(enabled = false, paused = true, guard = true),
            ),
        )
    }

    @Test
    fun resumeRefusesDeliberateSettingsOff() {
        assertFalse(
            AccessibilityLifecycle.shouldAct(
                LifecycleIntent.RESUME,
                snapshot(enabled = false, paused = false, guard = false),
            ),
        )
        // Guard armed but Remapper never paused it (user switched the service
        // off in Settings themselves): resume must refuse, per the README.
        assertFalse(
            AccessibilityLifecycle.shouldAct(
                LifecycleIntent.RESUME,
                snapshot(enabled = false, paused = false, guard = true),
            ),
        )
        assertFalse(
            AccessibilityLifecycle.shouldAct(
                LifecycleIntent.RESUME,
                snapshot(enabled = true, paused = true, guard = true),
            ),
        )
    }

    @Test
    fun restoreNeedsOptInAndAbsentService() {
        assertTrue(
            AccessibilityLifecycle.shouldAct(
                LifecycleIntent.RESTORE,
                snapshot(enabled = false, keep = true),
            ),
        )
        assertFalse(
            AccessibilityLifecycle.shouldAct(
                LifecycleIntent.RESTORE,
                snapshot(enabled = false, keep = false),
            ),
        )
        assertFalse(
            AccessibilityLifecycle.shouldAct(
                LifecycleIntent.RESTORE,
                snapshot(enabled = true, keep = true),
            ),
        )
    }

    @Test
    fun canResumeMirrorsTheResumeGate() {
        assertTrue(AccessibilityLifecycle.canResume(snapshot(paused = true)))
        assertFalse(AccessibilityLifecycle.canResume(snapshot(guard = true)))
        assertFalse(AccessibilityLifecycle.canResume(snapshot()))
    }
}
