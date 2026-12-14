package dev.lobha.remapper.action

import android.accessibilityservice.AccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit

/** Inline executor service: runs commands synchronously, records shutdown. */
private class InlineExecutorService : AbstractExecutorService() {
    var shutdownCalled = false
    override fun execute(command: Runnable) = command.run()
    override fun shutdown() {
        shutdownCalled = true
    }
    override fun shutdownNow(): MutableList<Runnable> = mutableListOf()
    override fun isShutdown(): Boolean = shutdownCalled
    override fun isTerminated(): Boolean = shutdownCalled
    override fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean = true
}

class KeyActionsAdapterTest {

    private class Harness {
        val globals = mutableListOf<Int>()
        var tapResult = true
        var taps = 0
        var cameraInFrontResult = true

        /** Scripted capture outcome: bitmap token delivered, or failure message. */
        var captureBitmap: String? = "shot"
        var captureFailure: String? = null
        var released = false

        var copyResult: String? = "copy"
        var copyThrows = false
        val saved = mutableListOf<String>()
        val toasts = mutableListOf<String>()
        val logs = mutableListOf<String>()

        /** Inline executor service: runs commands synchronously, records shutdown. */
        val executorService = InlineExecutorService()

        val adapter = KeyActionsAdapter<String>(
            performGlobal = { action ->
                globals += action
                true
            },
            tapShutterPort = {
                taps++
                tapResult
            },
            isCameraInFrontPort = { cameraInFrontResult },
            takeScreenshot = { onBitmap, onFailure ->
                val failure = captureFailure
                if (failure != null) {
                    onFailure(failure)
                } else {
                    onBitmap(captureBitmap ?: "shot") { released = true }
                }
            },
            screenshotExecutor = executorService,
            copyBitmap = {
                if (copyThrows) throw RuntimeException("copy boom")
                copyResult
            },
            saveScreenshot = { saved += it },
            toast = { toasts += it },
            log = { logs += it },
        )
    }

    @Test
    fun globalMapsEveryActionToItsPlatformConstant() {
        val h = Harness()

        assertTrue(h.adapter.global(GlobalAction.HOME))
        assertTrue(h.adapter.global(GlobalAction.BACK))
        assertTrue(h.adapter.global(GlobalAction.RECENTS))
        assertTrue(h.adapter.global(GlobalAction.LOCK_SCREEN))
        assertTrue(h.adapter.global(GlobalAction.SCREENSHOT))

        assertEquals(
            listOf(
                AccessibilityService.GLOBAL_ACTION_HOME,
                AccessibilityService.GLOBAL_ACTION_BACK,
                AccessibilityService.GLOBAL_ACTION_RECENTS,
                AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN,
                AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT,
            ),
            h.globals,
        )
    }

    @Test
    fun tapShutterDelegatesResult() {
        val h = Harness()

        assertTrue(h.adapter.tapShutter())
        h.tapResult = false
        assertFalse(h.adapter.tapShutter())
        assertEquals(2, h.taps)
    }

    @Test
    fun cameraInFrontDelegatesVerdict() {
        val h = Harness()

        assertTrue(h.adapter.isCameraInFront())
        h.cameraInFrontResult = false
        assertFalse(h.adapter.isCameraInFront())
    }

    @Test
    fun captureSuccessCopiesAndSaves() {
        val h = Harness()

        assertTrue(h.adapter.captureScreen())

        assertEquals(listOf("copy"), h.saved)
        assertTrue(h.toasts.isEmpty())
        // Hardware buffer released only after the copy completed.
        assertTrue(h.released)
    }

    @Test
    fun copyNullToastsFailureAndSkipsSave() {
        val h = Harness().apply { copyResult = null }

        assertTrue(h.adapter.captureScreen())

        assertEquals(listOf("Screenshot failed"), h.toasts)
        assertTrue(h.saved.isEmpty())
    }

    @Test
    fun copyThrowingToastsFailureAndSkipsSave() {
        val h = Harness().apply { copyThrows = true }

        assertTrue(h.adapter.captureScreen())

        assertEquals(listOf("Screenshot failed"), h.toasts)
        assertTrue(h.saved.isEmpty())
        assertEquals(1, h.logs.size)
        // Buffer released even when the copy throws.
        assertTrue(h.released)
    }

    @Test
    fun captureFailureToastsPortMessage() {
        val h = Harness().apply { captureFailure = "Screenshot failed (3)" }

        assertTrue(h.adapter.captureScreen())

        assertEquals(listOf("Screenshot failed (3)"), h.toasts)
        assertTrue(h.saved.isEmpty())
    }

    @Test
    fun closeShutsDownOwnedExecutor() {
        val h = Harness()

        h.adapter.close()

        assertTrue(h.executorService.shutdownCalled)
    }
}
