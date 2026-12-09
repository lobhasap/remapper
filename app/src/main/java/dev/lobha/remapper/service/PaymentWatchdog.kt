package dev.lobha.remapper.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import dev.lobha.remapper.Config

/**
 * The payment-resume watchdog, extracted from GestureService: it polls usage
 * stats while the key service is paused for a payment app and puts the
 * service back once the user has left. It lives or dies with the paused
 * state (started by [AccessibilityKeeper.pause], stopped by
 * [AccessibilityKeeper.noteServiceEnabled]), not with the sensor listener —
 * turning motion gestures off no longer disables payment auto-resume.
 */
object PaymentWatchdog {

    private const val TAG = "Remapper"
    private const val INTERVAL_MS = 5_000L

    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var running = false

    @Volatile
    private var appContext: Context? = null

    private val tick = object : Runnable {
        override fun run() {
            val context = appContext
            if (context != null) {
                try {
                    checkOnce(context)
                } catch (_: Exception) {
                    // A failed tick just retries on the next one.
                }
            }
            if (running) handler.postDelayed(this, INTERVAL_MS)
        }
    }

    /** Starts polling (idempotent). Called when the key service is paused. */
    fun start(context: Context) {
        appContext = context.applicationContext
        if (running) return
        running = true
        handler.postDelayed(tick, INTERVAL_MS)
    }

    /** Stops polling. Called whenever the key service is back on the list. */
    fun stop() {
        running = false
        handler.removeCallbacks(tick)
        appContext = null
    }

    /**
     * One poll: resume if Remapper itself paused the service and the
     * foreground app is no longer a watched payment app (activities resumed
     * before the pause timestamp never count). Returns true when it resumed.
     */
    internal fun checkOnce(context: Context): Boolean {
        val config = Config(context)
        if (!config.pausedForPayment) return false
        val since = config.pausedForPaymentAt
        val foreground = if (since > 0L) {
            ForegroundPackage.currentSince(context, since)
        } else {
            ForegroundPackage.current(context)
        }
        val snapshot = LifecycleSnapshot(
            serviceEnabled = false,
            pausedForPayment = true,
            paymentGuard = config.paymentGuard,
            keepAccessibility = config.keepAccessibility,
        )
        val shouldResume = AccessibilityLifecycle.canResume(snapshot) &&
            PaymentGuard.hasLeftPaymentApp(config.settings(), foreground, context.packageName)
        if (!shouldResume) return false
        Log.i(TAG, "payment app left ($foreground); resuming key service")
        return AccessibilityKeeper.resume(context)
    }
}
