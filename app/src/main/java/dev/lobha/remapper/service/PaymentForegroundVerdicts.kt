package dev.lobha.remapper.service

import dev.lobha.remapper.Settings

/**
 * The one owner of payment-guard foreground verdicts — both directions:
 *
 * - [shouldPause]: the pause trigger, decided from a window-change
 *   package (key-accessibility adapter). The cheap single-key armed
 *   check runs first; the full settings snapshot is read only when
 *   armed (window changes are frequent). Previously the adapter
 *   performed the cheap read, then a full snapshot, then
 *   [PaymentGuard.shouldPause] re-checked the same toggle it had
 *   just been gated on.
 * - [hasLeft]: the resume trigger, decided from the watchdog poll's
 *   foreground package (usage-stats adapter), against the same
 *   settings snapshot the lifecycle decision already read — instead
 *   of a second `settings()` read in the guardian tick.
 *
 * Execution (taking the service off/on the list, flags, notification,
 * watchdog) stays with [AccessibilityGuardian]; this module only
 * answers "is a watched payment app in front" / "has the user left".
 */
internal class PaymentForegroundVerdicts(
    private val paymentGuardArmed: () -> Boolean,
    private val settings: () -> Settings,
    private val ownPackage: () -> String,
) {

    /** True when the guard is armed and [foregroundPackage] is a watched app to hide from. */
    fun shouldPause(foregroundPackage: String?): Boolean =
        paymentGuardArmed() &&
            PaymentGuard.shouldPause(settings(), foregroundPackage, ownPackage())

    /** True when the user has left the payment flow (see [PaymentGuard.hasLeftPaymentApp]). */
    fun hasLeft(settings: Settings, foregroundPackage: String?): Boolean =
        PaymentGuard.hasLeftPaymentApp(settings, foregroundPackage, ownPackage())
}
