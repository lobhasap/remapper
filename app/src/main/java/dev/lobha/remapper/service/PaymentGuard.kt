package dev.lobha.remapper.service

import dev.lobha.remapper.Settings

/**
 * The payment-app policy, kept free of Android types so it is unit-tested.
 *
 * UPI and banking apps refuse to transact while an unrecognized accessibility
 * service is enabled, because one could read the screen (including the PIN
 * pad) and tap on the user's behalf. There is no way for a third-party app to
 * be exempted, so Remapper takes itself off the enabled-services list while a
 * chosen payment app is in front, and comes back when the user leaves it.
 */
object PaymentGuard {

    /** Well-known Indian UPI apps, watched by default. Any app can be added. */
    val PRESET_PACKAGES: List<String> = listOf(
        "com.google.android.apps.nbu.paisa.user", // Google Pay
        "com.phonepe.app", // PhonePe
        "net.one97.paytm", // Paytm (current UPI app)
        "com.paytm.android.app", // Paytm (older package id)
    )

    /** True when [foregroundPackage] is a watched app Remapper should hide from. */
    fun shouldPause(settings: Settings, foregroundPackage: String?, ownPackage: String): Boolean {
        if (!settings.paymentGuard) return false
        val pkg = foregroundPackage ?: return false
        return pkg != ownPackage && pkg in settings.paymentGuardApps
    }

    /**
     * Packages that never count as "the user left": credential prompts,
     * permission dialogs and friends resume their own activities mid-flow, and
     * resuming for them would put the service back while a payment is running.
     */
    val SYSTEM_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.systemui",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
    )

    /**
     * True for transient system surfaces that must never read as "left":
     * the [SYSTEM_PACKAGES] families plus their OEM forks. Xiaomi/HyperOS
     * hosts permission and credential prompts in its security manager
     * (`com.miui.securitycenter`, `com.miui.packageinstaller`), OnePlus/
     * Oppo theirs in ColorOS/OPlus security packages, and Samsung ships
     * its own permission controller — counting any of those as "left"
     * would auto-resume the service mid-payment-flow. The family checks
     * (permissioncontroller/packageinstaller/securitypermission/
     * safecenter segments) cover forks we have not enumerated; ordinary
     * OEM apps (gallery, video, settings) still count as left.
     */
    fun isTransientSystemSurface(packageName: String): Boolean =
        packageName in SYSTEM_PACKAGES ||
            packageName.contains("permissioncontroller") ||
            packageName.contains("packageinstaller") ||
            packageName.contains("securitypermission") ||
            packageName.contains("safecenter") ||
            packageName.endsWith(".securitycenter")

    /**
     * True when the foreground app is no longer a watched payment app and not
     * a transient system surface — the user has left the payment flow.
     * Independent of the payment-guard toggle: whether resuming is allowed
     * at all is the lifecycle's call ([AccessibilityLifecycle.canResume]).
     */
    fun hasLeftPaymentApp(
        settings: Settings,
        foregroundPackage: String?,
        ownPackage: String,
    ): Boolean {
        val pkg = foregroundPackage ?: return false
        return pkg != ownPackage && pkg !in settings.paymentGuardApps &&
            !isTransientSystemSurface(pkg)
    }
}
