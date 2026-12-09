package dev.lobha.remapper.service

import dev.lobha.remapper.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentGuardTest {

    private val ownPackage = "dev.lobha.remapper"
    private val gpay = "com.google.android.apps.nbu.paisa.user"

    private fun settings(
        paymentGuard: Boolean = true,
        paymentGuardApps: Set<String> = setOf(gpay),
    ) = Settings(
        consumeKey = true,
        cameraShutter = true,
        gesturesEnabled = true,
        onlyWhenUnlocked = false,
        ignoreGesturesWhenLocked = false,
        ignoreCameraWhenLocked = false,
        batteryGuard = false,
        batteryGuardPercent = 15,
        batteryGuardSaver = true,
        hapticStrength = 2,
        chopSensitivity = 1f,
        twistSensitivity = 1f,
        keepAccessibility = false,
        paymentGuard = paymentGuard,
        paymentGuardApps = paymentGuardApps,
    )

    @Test
    fun pausesOnlyForWatchedAppsWhileEnabled() {
        assertTrue(PaymentGuard.shouldPause(settings(), gpay, ownPackage))
        assertFalse(PaymentGuard.shouldPause(settings(), "com.example.other", ownPackage))
        assertFalse(PaymentGuard.shouldPause(settings(paymentGuard = false), gpay, ownPackage))
        assertFalse(PaymentGuard.shouldPause(settings(paymentGuardApps = emptySet()), gpay, ownPackage))
    }

    @Test
    fun unknownOrOwnForegroundNeverPauses() {
        assertFalse(PaymentGuard.shouldPause(settings(), null, ownPackage))
        assertFalse(
            PaymentGuard.shouldPause(
                settings(paymentGuardApps = setOf(ownPackage)),
                ownPackage,
                ownPackage,
            ),
        )
    }

    @Test
    fun resumesOnceAWatchedAppIsLeft() {
        assertTrue(PaymentGuard.shouldResume(settings(), "com.example.other", ownPackage))
        assertFalse(PaymentGuard.shouldResume(settings(), gpay, ownPackage))
        assertFalse(PaymentGuard.shouldResume(settings(paymentGuard = false), "com.example.other", ownPackage))
    }

    @Test
    fun unknownOrOwnForegroundNeverResumes() {
        // No usage access or a just-turned-on screen: stay paused, the safe side.
        assertFalse(PaymentGuard.shouldResume(settings(), null, ownPackage))
        assertFalse(PaymentGuard.shouldResume(settings(), ownPackage, ownPackage))
    }

    @Test
    fun transientSystemUiNeverResumes() {
        // Credential prompts and permission dialogs resume mid-payment; coming
        // back for them would re-flag the payment at PIN time.
        for (pkg in PaymentGuard.SYSTEM_PACKAGES) {
            assertFalse(
                "should not resume for $pkg",
                PaymentGuard.shouldResume(settings(), pkg, ownPackage),
            )
        }
        assertTrue(PaymentGuard.shouldResume(settings(), "com.nothing.launcher", ownPackage))
    }

    @Test
    fun hasLeftIgnoresTheGuardToggle() {
        // The watchdog gates on the lifecycle's canResume (paused flag OR
        // guard), so "has left" itself must not depend on the toggle: with
        // the guard off mid-pause, a non-watched foreground still counts.
        assertTrue(
            PaymentGuard.hasLeftPaymentApp(
                settings(paymentGuard = false),
                "com.example.other",
                ownPackage,
            ),
        )
        assertFalse(PaymentGuard.hasLeftPaymentApp(settings(), gpay, ownPackage))
        assertFalse(PaymentGuard.hasLeftPaymentApp(settings(), null, ownPackage))
        assertFalse(PaymentGuard.hasLeftPaymentApp(settings(), ownPackage, ownPackage))
        for (pkg in PaymentGuard.SYSTEM_PACKAGES) {
            assertFalse(
                "system package $pkg is not 'left'",
                PaymentGuard.hasLeftPaymentApp(settings(), pkg, ownPackage),
            )
        }
    }

    @Test
    fun presetsCoverTheKnownUpiApps() {
        assertEquals(
            setOf(
                "com.google.android.apps.nbu.paisa.user",
                "com.phonepe.app",
                "net.one97.paytm",
                "com.paytm.android.app",
            ),
            PaymentGuard.PRESET_PACKAGES.toSet(),
        )
        assertFalse(ownPackage in PaymentGuard.PRESET_PACKAGES)
    }
}
