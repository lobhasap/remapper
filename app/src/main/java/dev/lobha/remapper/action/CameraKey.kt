package dev.lobha.remapper.action

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore

/**
 * Camera-shutter policy for the Essential Key. Hides which packages count as a
 * camera; the caller supplies the active window and the tap capability.
 */
class CameraKey(
    private val discoverPackages: () -> Set<String>,
    private val windowPackage: () -> String?,
    private val tapShutter: () -> Boolean,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private var foregroundPackage: String? = null
    private var cameraPackages: Set<String> = discoverPackages()
    private var lastDiscoveredAt: Long = nowMs()

    /** The accessibility layer forwards window changes here. */
    fun onForeground(packageName: String) {
        foregroundPackage = packageName
    }

    /** True when a camera app is in front: the active window wins, else the last known one. */
    fun isCameraInFront(): Boolean {
        refreshIfStale()
        val pkg = windowPackage() ?: foregroundPackage
        return pkg != null && pkg in cameraPackages
    }

    // Camera apps installed while the service stays connected would never
    // enter a list captured at (re)connect, so rediscover at most once a
    // minute, lazily, at decision time (key presses are human-paced, and
    // discovery is two intent queries).
    private fun refreshIfStale() {
        val now = nowMs()
        if (now - lastDiscoveredAt >= REFRESH_MS) {
            lastDiscoveredAt = now
            cameraPackages = discoverPackages()
        }
    }

    /** Taps the shutter of the camera in front. */
    fun tap(): Boolean = tapShutter()

    private companion object {
        const val REFRESH_MS = 60_000L
    }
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
