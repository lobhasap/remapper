package dev.lobha.remapper.action

/**
 * One node of a camera window tree, flattened in breadth-first order
 * for [ShutterMatcher]. The Android adapter builds these from the
 * live accessibility tree; matching itself is pure.
 */
internal data class ShutterNodeSnapshot(
    val viewId: String?,
    val contentDescription: String?,
    val visibleToUser: Boolean,
)

/**
 * The shutter-node matching policy, extracted from the Android tap
 * adapter so the priorities are JVM-testable: concrete known view ids
 * first (fastest, most precise), then nearest breadth-first exact
 * label / shutter-id substring, then the first loose label match as
 * fallback. Semantics are unchanged from the inline search this
 * replaces (same id list, same label sets, same BFS order).
 */
internal object ShutterMatcher {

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

    /**
     * Index into [nodesInBfsOrder] of the shutter node to tap, or null
     * when nothing matches.
     */
    fun findIndex(nodesInBfsOrder: List<ShutterNodeSnapshot>): Int? {
        // Known ids first, in list order: the first visible node with
        // that exact id anywhere in the tree wins over label guesses.
        for (id in knownIds) {
            val index = nodesInBfsOrder.indexOfFirst { it.visibleToUser && it.viewId == id }
            if (index >= 0) return index
        }

        // Breadth-first: nearest matching nodes win. Exact matches
        // return immediately; the first loose match is the fallback.
        var loose: Int? = null
        for ((index, node) in nodesInBfsOrder.withIndex()) {
            if (!node.visibleToUser) continue
            val desc = node.contentDescription?.lowercase().orEmpty()
            val id = node.viewId.orEmpty()
            if (desc in exactLabels) return index
            if (id.contains("shutter") || id.contains("capture_button")) return index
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
                loose = index
            }
        }
        return loose
    }
}
