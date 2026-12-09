package dev.lobha.remapper.service

/**
 * One snapshot of everything the accessibility lifecycle decides from: whether
 * the key service is currently on the enabled list, whether Remapper itself
 * paused it for a payment app, and the two opt-ins. Pure, so the whole
 * transition matrix is JVM-tested.
 */
data class LifecycleSnapshot(
    val serviceEnabled: Boolean,
    val pausedForPayment: Boolean,
    val paymentGuard: Boolean,
    val keepAccessibility: Boolean,
)

/** What a caller is asking the lifecycle to do. */
enum class LifecycleIntent { PAUSE, RESUME, RESTORE }

/**
 * The accessibility-service lifecycle state machine, kept free of Android
 * types so it is unit-tested. [AccessibilityKeeper] is the adapter that
 * executes these decisions against Settings.Secure; every entry point (boot,
 * tile, notification action, gesture watcher, UI button) asks here first
 * instead of re-deriving preconditions.
 */
object AccessibilityLifecycle {

    fun shouldAct(intent: LifecycleIntent, snapshot: LifecycleSnapshot): Boolean = when (intent) {
        // Pause only makes sense while the service is on the list.
        LifecycleIntent.PAUSE -> snapshot.serviceEnabled

        // Resume is allowed when Remapper itself paused the service (even if
        // the user has since toggled the payment guard off mid-pause), or
        // while the guard is armed. A service the user switched off in
        // Settings themselves — not paused by Remapper, guard off — is never
        // resurrected by a tile tap or notification action.
        LifecycleIntent.RESUME ->
            !snapshot.serviceEnabled && canResume(snapshot)

        // Boot/update restore: the user's keep-enabled opt-in, regardless of
        // any pause that was in flight across the reboot (the flag clears
        // when the service reconnects).
        LifecycleIntent.RESTORE ->
            snapshot.keepAccessibility && !snapshot.serviceEnabled
    }

    /** Whether putting the service back is permitted from this snapshot. */
    fun canResume(snapshot: LifecycleSnapshot): Boolean =
        snapshot.pausedForPayment || snapshot.paymentGuard
}
