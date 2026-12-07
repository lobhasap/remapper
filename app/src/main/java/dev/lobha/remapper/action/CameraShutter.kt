package dev.lobha.remapper.action

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Takes a photo (or starts/stops a video) in whichever camera app is in front by
 * tapping that app's shutter button.
 *
 * Camera apps rarely expose a clickable shutter node: the Nothing camera reports an
 * ImageView with clickable=false and handles the touch itself. So we find the shutter
 * node and inject a tap at its centre with dispatchGesture.
 */
object CameraShutter {

    /** Concrete ids are faster and more precise than guessing from labels. */
    private val knownIds = listOf(
        "com.nothing.camera:id/photo_shutter_button_photo",
        "com.nothing.camera:id/shutter_button_video_start",
        "com.nothing.camera:id/shutter_button_video_stop",
        "com.android.camera2:id/shutter_button",
        "com.google.android.GoogleCamera:id/shutter_button",
        "com.sec.android.app.camera:id/shutter_button",
    )

    private val exactLabels = setOf(
        "take photo", "take picture", "take selfie", "shutter", "capture",
        "start video", "stop video", "stop recording", "record video", "take video",
    )

    /** Returns true when a shutter was found and the tap was dispatched. */
    fun tap(service: AccessibilityService): Boolean {
        val root = service.rootInActiveWindow ?: return false
        val node = findShutter(root) ?: return false
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        return tapNode(service, node)
    }

    private fun findShutter(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        knownIds.forEach { id ->
            root.findAccessibilityNodeInfosByViewId(id)
                .firstOrNull { it.isVisibleToUser }
                ?.let { return it }
        }

        // Breadth-first: nearest matching nodes win, and big camera trees stay cheap.
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var loose: AccessibilityNodeInfo? = null
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
            val id = node.viewIdResourceName.orEmpty()
            if (node.isVisibleToUser) {
                if (desc in exactLabels) return node
                if (id.contains("shutter") || id.contains("capture_button")) return node
                if (
                    loose == null && (
                        desc.contains("shutter") ||
                            desc.startsWith("take photo") ||
                            desc.startsWith("take picture") ||
                            desc.startsWith("start video") ||
                            desc.startsWith("stop video") ||
                            desc.startsWith("stop recording")
                        )
                ) {
                    loose = node
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return loose
    }

    private fun tapNode(service: AccessibilityService, node: AccessibilityNodeInfo): Boolean {
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.isEmpty) return false
        val path = Path().apply {
            moveTo(bounds.exactCenterX(), bounds.exactCenterY())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 50L))
            .build()
        return service.dispatchGesture(gesture, null, null)
    }
}
