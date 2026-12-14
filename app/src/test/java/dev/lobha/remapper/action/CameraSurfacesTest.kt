package dev.lobha.remapper.action

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraSurfacesTest {

    @Test
    fun knownPackagesCoverCurrentAndCrossBrandCameras() {
        val expected = setOf(
            "com.nothing.camera",
            "com.android.camera",
            "com.android.camera2",
            "com.google.android.GoogleCamera",
            "com.sec.android.app.camera",
            "com.oneplus.camera",
            "com.miui.camera",
        )

        assertEquals(expected, CameraSurfaces.knownPackages)
        assertTrue(CameraSurfaces.isKnownCameraPackage("com.oneplus.camera"))
        assertTrue(CameraSurfaces.isKnownCameraPackage("com.miui.camera"))
        assertFalse(CameraSurfaces.isKnownCameraPackage("com.example.notes"))
        assertFalse(CameraSurfaces.isKnownCameraPackage(null))
    }

    @Test
    fun knownShutterIdsKeepPreviousPriorityAndBelongToTheirSurface() {
        // Nothing ids first (list-order priority the matcher relies on),
        // then AOSP camera2, Google, Samsung — as before consolidation.
        assertEquals(
            listOf(
                "com.nothing.camera:id/photo_shutter_button_photo",
                "com.nothing.camera:id/shutter_button_video_start",
                "com.nothing.camera:id/shutter_button_video_stop",
                "com.android.camera2:id/shutter_button",
                "com.google.android.GoogleCamera:id/shutter_button",
                "com.sec.android.app.camera:id/shutter_button",
            ),
            CameraSurfaces.knownShutterIds,
        )

        for (surface in CameraSurfaces.surfaces) {
            for (id in surface.knownShutterIds) {
                assertTrue("$id belongs to ${surface.packageName}", id.startsWith("${surface.packageName}:id/"))
            }
        }
        assertEquals(
            CameraSurfaces.knownShutterIds.size,
            CameraSurfaces.knownShutterIds.toSet().size,
        )
    }

    @Test
    fun surfaceLookupIsExact() {
        assertNotNull(CameraSurfaces.surfaceForPackage("com.google.android.GoogleCamera"))
        assertNull(CameraSurfaces.surfaceForPackage("com.google.android.GoogleCameraClone"))
        assertNull(CameraSurfaces.surfaceForPackage(null))
    }
}
