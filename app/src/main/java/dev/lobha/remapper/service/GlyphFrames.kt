package dev.lobha.remapper.service

/** Which rear-panel implementation a device needs. */
internal enum class GlyphPanelKind { MATRIX, SEGMENT, NONE }

/**
 * Pure panel-selection precedence, fed by the glyph source set's SDK
 * probes: any matrix length (> 0) wins, then known segment models or a
 * Nothing-branded device (models newer than the SDK's hardcoded list),
 * else none.
 */
internal fun selectGlyphPanelKind(
    matrixLength: Int,
    knownSegment: Boolean,
    nothingBrand: Boolean,
): GlyphPanelKind = when {
    matrixLength > 0 -> GlyphPanelKind.MATRIX
    knownSegment || nothingBrand -> GlyphPanelKind.SEGMENT
    else -> GlyphPanelKind.NONE
}

/**
 * Pure frame resampling for panels whose grid differs from the authored
 * 25x25 animations (13x13 on Phone (4a) Pro): each source cell maps to
 * its target cell by integer scaling, collisions keep the maximum
 * intensity so thin lines stay visible. Identity at equal sizes.
 * Extracted from the matrix adapter's Bitmap code so the mapping is
 * JVM-testable.
 */
internal object GlyphFrameMapping {

    fun downsample(
        frame: List<RearCell>,
        targetLength: Int,
        sourceLength: Int = REAR_MATRIX_SIZE,
    ): List<RearCell> {
        if (targetLength <= 0 || targetLength == sourceLength) return frame
        val best = mutableMapOf<Pair<Int, Int>, Float>()
        for (cell in frame) {
            if (cell.x !in 0 until sourceLength || cell.y !in 0 until sourceLength) continue
            val key = (cell.x * targetLength / sourceLength) to
                (cell.y * targetLength / sourceLength)
            val previous = best[key]
            if (previous == null || cell.intensity > previous) {
                best[key] = cell.intensity
            }
        }
        return best.entries.map { (pos, intensity) -> RearCell(pos.first, pos.second, intensity) }
    }
}
