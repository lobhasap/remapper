package dev.lobha.remapper.action

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraKeyTest {

    private var window: String? = null
    private var tapped = 0
    private var tapResult = true

    private fun key(packages: Set<String> = setOf("cam.app", "other.cam")) = CameraKey(
        discoverPackages = { packages },
        windowPackage = { window },
        tapShutter = {
            tapped++
            tapResult
        },
    )

    @Test
    fun noWindowAndNoForegroundIsNotACamera() {
        assertFalse(key().isCameraInFront())
    }

    @Test
    fun activeWindowWins() {
        window = "cam.app"
        assertTrue(key().isCameraInFront())
    }

    @Test
    fun fallsBackToTheLastForegroundPackage() {
        val k = key()
        k.onForeground("other.cam")
        assertTrue(k.isCameraInFront())
    }

    @Test
    fun windowBeatsAStaleForeground() {
        val k = key()
        k.onForeground("cam.app")
        window = "com.example.notes"
        assertFalse(k.isCameraInFront())
    }

    @Test
    fun unknownPackageIsNotACamera() {
        window = "com.example.notes"
        assertFalse(key().isCameraInFront())
    }

    @Test
    fun staleCameraListRefreshesAfterInterval() {
        var now = 0L
        var packages = setOf("cam.app")
        var discovers = 0
        val k = CameraKey(
            discoverPackages = {
                discovers++
                packages
            },
            windowPackage = { window },
            tapShutter = { true },
            nowMs = { now },
        )
        window = "new.cam"
        assertFalse(k.isCameraInFront())
        assertEquals(1, discovers)

        // Within the refresh interval the cached list is used as-is, even
        // though discovery would now return the new camera.
        packages = setOf("cam.app", "new.cam")
        now = 30_000
        assertFalse(k.isCameraInFront())
        assertEquals(1, discovers)

        // Past the interval the list is rediscovered and recognised.
        now = 61_000
        assertTrue(k.isCameraInFront())
        assertEquals(2, discovers)
    }

    @Test
    fun tapDelegatesToTheShutter() {
        val k = key()
        assertTrue(k.tap())
        assertEquals(1, tapped)

        tapResult = false
        assertFalse(k.tap())
        assertEquals(2, tapped)
    }
}
