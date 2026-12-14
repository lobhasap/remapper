package dev.lobha.remapper.action

import android.accessibilityservice.AccessibilityService
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService

/**
 * Production [KeyActions] adapter, extracted from the Essential Key
 * accessibility service (which keeps only press + payment-guard
 * lifecycle): global-action mapping, shutter tap, and the screenshot
 * capture→copy→save pipeline live here behind the existing interface,
 * with every Android edge as an injected port so the whole composition
 * — global-fails-to-capture fallback included — is JVM-testable.
 * Generic over the screenshot token (Graphics `Bitmap` in production)
 * so tests drive it with plain values instead of Android stubs.
 *
 * The capture port hands over the wrapped bitmap plus a release action
 * for its backing hardware buffer: the wrapped bitmap shares that
 * buffer's memory, so the adapter copies first and only then releases
 * (in the executor finally), exactly as the inline original did.
 *
 * Failure reporting is preserved exactly: copy failure toasts
 * "Screenshot failed", capture failure toasts "Screenshot failed
 * (code)" (formatted by the capture port), save success/failure
 * toasts stay inside [ScreenshotSaver]. [captureScreen] always
 * returns true (the pipeline is async; failures surface via toast).
 */
internal class KeyActionsAdapter<B>(
    private val performGlobal: (Int) -> Boolean,
    private val tapShutterPort: () -> Boolean,
    private val isCameraInFrontPort: () -> Boolean = { false },
    private val takeScreenshot: (onBitmap: (B, () -> Unit) -> Unit, onFailure: (String) -> Unit) -> Unit,
    private val screenshotExecutor: Executor,
    private val copyBitmap: (B) -> B?,
    private val saveScreenshot: (B) -> Unit,
    private val toast: (String) -> Unit,
    private val log: (String) -> Unit = {},
) : KeyActions {

    override fun global(action: GlobalAction): Boolean = performGlobal(
        when (action) {
            GlobalAction.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            GlobalAction.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
            GlobalAction.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
            GlobalAction.LOCK_SCREEN -> AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
            GlobalAction.SCREENSHOT -> AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
        },
    )

    override fun tapShutter(): Boolean = tapShutterPort()

    override fun isCameraInFront(): Boolean = isCameraInFrontPort()

    override fun captureScreen(): Boolean {
        takeScreenshot(
            { bitmap, release ->
                screenshotExecutor.execute {
                    try {
                        val copy = try {
                            copyBitmap(bitmap)
                        } catch (t: Throwable) {
                            log("screenshot copy failed: ${t.message}")
                            null
                        }
                        if (copy == null) {
                            toast("Screenshot failed")
                            return@execute
                        }
                        saveScreenshot(copy)
                    } finally {
                        release()
                    }
                }
            },
            { message -> toast(message) },
        )
        return true
    }

    /** Shuts the owned screenshot executor down (service destroy). */
    fun close() {
        (screenshotExecutor as? ExecutorService)?.shutdown()
    }
}
