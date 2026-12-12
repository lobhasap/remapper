package dev.lobha.remapper.action

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore

/**
 * Camera-shutter policy for the Essential Key. Hides which packages count as a
 * camera; the caller supplies the active window and the tap capability.
 */
class CameraKey(
    private val cameraPackages: Set<String>,
    private val windowPackage: () -> String?,
    private val tapShutter: () -> Boolean,
) {
    private var foregroundPackage: String? = null

    /** The accessibility layer forwards window changes here. */
    fun onForeground(packageName: String) {
        foregroundPackage = packageName
    }

    /** True when a camera app is in front: the active window wins, else the last known one. */
    fun isCameraInFront(): Boolean {
        val pkg = windowPackage() ?: foregroundPackage
        return pkg != null && pkg in cameraPackages
    }

    /** Taps the shutter of the camera in front. */
    fun tap(): Boolean = tapShutter()
}

/** Known camera packages plus whatever handles a camera intent. */
fun discoverCameraPackages(packageManager: PackageManager): Set<String> {
    val found = mutableSetOf(
        "com.nothing.camera",
        "com.android.camera",
        "com.android.camera2",
        "com.google.android.GoogleCamera",
        "com.sec.android.app.camera",
    )
    // Only dedicated camera intents: ACTION_IMAGE_CAPTURE also matches
    // document scanners and note apps, where the Essential Key must stay a
    // normal mapped press instead of becoming a shutter.
    listOf(
        MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA,
        MediaStore.INTENT_ACTION_VIDEO_CAMERA,
    ).forEach { action ->
        packageManager.queryIntentActivities(Intent(action), 0).forEach {
            found += it.activityInfo.packageName
        }
    }
    return found
}
