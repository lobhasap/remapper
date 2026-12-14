package dev.lobha.remapper.action

import java.util.Locale

/**
 * One node of a camera window tree, flattened in breadth-first order
 * for [ShutterMatcher]. The Android adapter builds these from the
 * live accessibility tree; matching itself is pure. [text] rides
 * along because some OEM cameras expose the shutter label as node
 * text rather than a content description.
 */
internal data class ShutterNodeSnapshot(
    val viewId: String?,
    val contentDescription: String?,
    val visibleToUser: Boolean,
    val text: String? = null,
)

/**
 * The shutter-node matching policy, extracted from the Android tap
 * adapter so the priorities are JVM-testable: concrete known view ids
 * first (fastest, most precise), then nearest breadth-first exact
 * label / shutter-id substring, then the first loose label match as
 * fallback. Brand facts (ids, labels) live in [CameraSurfaces]; both
 * the content description and the node text are tried as labels.
 */
internal object ShutterMatcher {

    /**
     * Index into [nodesInBfsOrder] of the shutter node to tap, or null
     * when nothing matches.
     */
    fun findIndex(nodesInBfsOrder: List<ShutterNodeSnapshot>): Int? {
        // Known ids first, in table order: the first visible node with
        // that exact id anywhere in the tree wins over label guesses.
        for (id in CameraSurfaces.knownShutterIds) {
            val index = nodesInBfsOrder.indexOfFirst { it.visibleToUser && it.viewId == id }
            if (index >= 0) return index
        }

        // Breadth-first: nearest matching nodes win. Exact matches
        // return immediately; the first loose match is the fallback.
        var loose: Int? = null
        for ((index, node) in nodesInBfsOrder.withIndex()) {
            if (!node.visibleToUser) continue
            val labels = listOf(node.contentDescription, node.text)
                .map { it?.trim()?.lowercase(Locale.ROOT).orEmpty() }
                .filter { it.isNotEmpty() }
            val id = node.viewId.orEmpty().lowercase(Locale.ROOT)
            if (labels.any { it in CameraSurfaces.exactDescriptions }) return index
            if (CameraSurfaces.shutterIdSubstrings.any { id.contains(it) }) return index
            if (
                loose == null &&
                    labels.any { label ->
                        CameraSurfaces.looseDescriptionContains.any { label.contains(it) } ||
                            CameraSurfaces.looseDescriptionPrefixes.any { label.startsWith(it) }
                    }
            ) {
                loose = index
            }
        }
        return loose
    }
}
