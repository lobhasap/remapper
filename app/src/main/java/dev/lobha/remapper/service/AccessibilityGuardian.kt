package dev.lobha.remapper.service

import dev.lobha.remapper.Config

/** Pure list helpers: add [service] to a colon-separated enabled-services list exactly once. */
internal fun addServiceEntry(existing: String?, service: String): String {
    val current = existing.orEmpty().split(':').filter { it.isNotBlank() }
    if (service in current) return current.joinToString(":")
    return (current + service).joinToString(":")
}

/** Pure list helpers: remove [service] from the list, keeping every other service and the order. */
internal fun removeServiceEntry(existing: String?, service: String): String =
    existing.orEmpty().split(':')
        .filter { it.isNotBlank() && it != service }
        .joinToString(":")

/** The enabled-accessibility-services list seam (Settings.Secure in production). */
internal interface SecureListStore {
    fun containsOwn(): Boolean
    fun putOwn(present: Boolean): Boolean
}

/** The paused-for-payments notification seam. */
internal interface GuardianNotifier {
    fun showPaused()
    fun cancel()
}

/** The Quick Settings tile refresh seam. */
internal interface GuardianTileUpdater {
    fun refresh()
}

/** The payment watchdog polling seam. */
internal interface WatchdogScheduler {
    fun start()
    fun stop()
}

/**
 * The one owner of the accessibility-service lifecycle: snapshot assembly,
 * the pause/resume/restore decision, and execution (list writes, pause flags,
 * notification, tile update, watchdog pairing) as one atomic sequence behind
 * a small interface. Entry points (boot, tile, notification action, watchdog
 * tick, UI button, service connect) ask here instead of re-deriving
 * preconditions or fake snapshots. Android edges sit behind ports; tests
 * drive the whole pause/resume story with fakes.
 */
internal class AccessibilityGuardian(
    private val listStore: SecureListStore,
    private val notifier: GuardianNotifier,
    private val tileUpdater: GuardianTileUpdater,
    private val watchdog: WatchdogScheduler,
    private val foreground: () -> String?,
    private val foregroundSince: (Long) -> String?,
    private val config: () -> Config,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val ownPackage: () -> String,
    private val log: (String) -> Unit = {},
) {

    fun snapshot(config: Config): LifecycleSnapshot = LifecycleSnapshot(
        serviceEnabled = listStore.containsOwn(),
        pausedForPayment = config.pausedForPayment,
        paymentGuard = config.paymentGuard,
        keepAccessibility = config.keepAccessibility,
    )

    /** Re-enables the service if the user opted in and the permission is granted; clears any in-flight pause. */
    fun restore(): Boolean {
        val cfg = config()
        if (!AccessibilityLifecycle.shouldAct(LifecycleIntent.RESTORE, snapshot(cfg))) {
            return false
        }
        if (!listStore.putOwn(true)) return false
        clearPausedState(cfg)
        return true
    }

    /**
     * Takes the service off the list so payment apps stop flagging it, and
     * remembers that Remapper paused it (so [resume] may put it back). Posts
     * the ongoing notification and starts the watchdog as one sequence.
     */
    fun pause(): Boolean {
        val cfg = config()
        if (!AccessibilityLifecycle.shouldAct(LifecycleIntent.PAUSE, snapshot(cfg))) {
            return false
        }
        if (!listStore.putOwn(false)) return false
        cfg.pausedForPayment = true
        cfg.pausedForPaymentAt = nowMs()
        notifier.showPaused()
        tileUpdater.refresh()
        watchdog.start()
        return true
    }

    /**
     * Puts the service back after [pause]. Refuses when the user turned the
     * service off in Settings themselves (not paused by Remapper, guard off),
     * so a tile tap can never undo a deliberate Settings toggle.
     */
    fun resume(): Boolean {
        val cfg = config()
        val snap = snapshot(cfg)
        if (snap.serviceEnabled) {
            clearPausedState(cfg)
            return false
        }
        if (!AccessibilityLifecycle.shouldAct(LifecycleIntent.RESUME, snap)) return false
        if (!listStore.putOwn(true)) return false
        clearPausedState(cfg)
        tileUpdater.refresh()
        return true
    }

    /** The one pause/resume choice both the tile and the in-app button share. */
    fun toggle(): Boolean =
        if (listStore.containsOwn()) pause() else resume()

    /** Any path that brings the service back clears the paused state. */
    fun noteServiceEnabled() {
        clearPausedState(config())
    }

    private fun clearPausedState(cfg: Config) {
        watchdog.stop()
        cfg.pausedForPayment = false
        cfg.pausedForPaymentAt = 0L
        notifier.cancel()
    }

    /**
     * One watchdog poll: resume if Remapper itself paused the service and the
     * foreground app is no longer a watched payment app (activities resumed
     * before the pause timestamp never count). Returns true when it resumed.
     */
    fun tick(): Boolean {
        val cfg = config()
        if (!cfg.pausedForPayment) return false
        val since = cfg.pausedForPaymentAt
        val foregroundPackage = if (since > 0L) {
            foregroundSince(since)
        } else {
            foreground()
        }
        val shouldResume = AccessibilityLifecycle.canResume(snapshot(cfg)) &&
            PaymentGuard.hasLeftPaymentApp(cfg.settings(), foregroundPackage, ownPackage())
        if (!shouldResume) return false
        log("payment app left ($foregroundPackage); resuming key service")
        return resume()
    }
}
