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
 *
 * This object is the Android adapter half of the camera-shutter module
 * ([CameraKey] owns the foreground verdict and discovery,
 * [ShutterMatcher] owns the pure matching policy): it snapshots the
 * live tree breadth-first and taps the matched node.
 */
object CameraShutter {

    /** Snapshot cap: camera trees are small; the cap only guards pathological windows. */
    private const val MAX_SNAPSHOT_NODES = 4096

    /** Returns true when a shutter was found and the tap was dispatched. */
    fun tap(service: AccessibilityService): Boolean {
        val root = service.rootInActiveWindow ?: return false
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        val snapshots = mutableListOf<ShutterNodeSnapshot>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && nodes.size < MAX_SNAPSHOT_NODES) {
            val node = queue.removeFirst()
            nodes += node
            snapshots += ShutterNodeSnapshot(
                viewId = node.viewIdResourceName,
                contentDescription = node.contentDescription?.toString(),
                visibleToUser = node.isVisibleToUser,
                text = node.text?.toString(),
            )
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        val index = ShutterMatcher.findIndex(snapshots) ?: return false
        val node = nodes[index]
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        return tapNode(service, node)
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
