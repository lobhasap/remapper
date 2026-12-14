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
    ) = Settings.defaults().copy(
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
        assertTrue(PaymentGuard.hasLeftPaymentApp(settings(), "com.example.other", ownPackage))
        assertFalse(PaymentGuard.hasLeftPaymentApp(settings(), gpay, ownPackage))
    }

    @Test
    fun unknownOrOwnForegroundNeverResumes() {
        // No usage access or a just-turned-on screen: stay paused, the safe side.
        assertFalse(PaymentGuard.hasLeftPaymentApp(settings(), null, ownPackage))
        assertFalse(PaymentGuard.hasLeftPaymentApp(settings(), ownPackage, ownPackage))
    }

    @Test
    fun transientSystemUiNeverResumes() {
        // Credential prompts and permission dialogs resume mid-payment; coming
        // back for them would re-flag the payment at PIN time.
        for (pkg in PaymentGuard.SYSTEM_PACKAGES) {
            assertFalse(
                "should not resume for $pkg",
                PaymentGuard.hasLeftPaymentApp(settings(), pkg, ownPackage),
            )
        }
        assertTrue(PaymentGuard.hasLeftPaymentApp(settings(), "com.nothing.launcher", ownPackage))
    }

    @Test
    fun oemCredentialSurfacesNeverResume() {
        // Xiaomi/HyperOS, OxygenOS/ColorOS and Samsung host permission /
        // credential prompts in their own security packages; resuming
        // for any of them re-enables the service mid-payment-flow.
        val oemSurfaces = listOf(
            "com.miui.securitycenter",
            "com.miui.packageinstaller",
            "com.oplus.securitypermission",
            "com.coloros.securitypermission",
            "com.oplus.safecenter",
            "com.coloros.safecenter",
            "com.samsung.android.permissioncontroller",
        )
        for (pkg in oemSurfaces) {
            assertTrue("$pkg is transient", PaymentGuard.isTransientSystemSurface(pkg))
            assertFalse(
                "should not resume for $pkg",
                PaymentGuard.hasLeftPaymentApp(settings(), pkg, ownPackage),
            )
        }
        // Ordinary OEM apps still count as leaving the payment flow.
        for (pkg in listOf("com.miui.gallery", "com.coloros.video", "com.android.settings")) {
            assertTrue("$pkg counts as left", PaymentGuard.hasLeftPaymentApp(settings(), pkg, ownPackage))
        }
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
