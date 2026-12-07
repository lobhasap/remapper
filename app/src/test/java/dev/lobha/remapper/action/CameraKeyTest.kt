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
        cameraPackages = packages,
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
    fun tapDelegatesToTheShutter() {
        val k = key()
        assertTrue(k.tap())
        assertEquals(1, tapped)

        tapResult = false
        assertFalse(k.tap())
        assertEquals(2, tapped)
    }
}
