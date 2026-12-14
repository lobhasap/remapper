package dev.lobha.remapper.service

import dev.lobha.remapper.RearTextStyle
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Reading direction for rear-text motion (scroll/reveal travel). */
internal enum class RearTextDirection { LTR, RTL }

/**
 * Raster metrics for one rear panel length. The Phone (3) 25x25 values
 * (14px text, baseline 18, 4px total horizontal padding) are the
 * reference; other matrix lengths scale proportionally instead of
 * receiving a 25-row raster as an afterthought.
 */
internal data class RearTextRasterMetrics(
    val panelLength: Int,
    val height: Int,
    val textSize: Float,
    val baseline: Float,
    val horizontalPadding: Int,
    val textX: Float,
) {
    companion object {
        fun forPanelLength(panelLength: Int): RearTextRasterMetrics {
            val length = panelLength.takeIf { it > 0 } ?: REAR_MATRIX_SIZE
            val scale = length / REAR_MATRIX_SIZE.toFloat()
            val padding = max(2, (4 * scale).roundToInt())
            return RearTextRasterMetrics(
                panelLength = length,
                height = length,
                textSize = 14f * scale,
                baseline = 18f * scale,
                horizontalPadding = padding,
                textX = padding / 2f,
            )
        }
    }
}

/**
 * Direction of the first strong directional character, mirroring the
 * usual paragraph-direction rule; digits and punctuation are weak and
 * skipped. Empty or directionless text is LTR.
 */
internal fun rearTextDirection(text: String): RearTextDirection {
    var i = 0
    while (i < text.length) {
        val codePoint = text.codePointAt(i)
        when (Character.getDirectionality(codePoint).toInt()) {
            Character.DIRECTIONALITY_LEFT_TO_RIGHT.toInt() -> return RearTextDirection.LTR
            Character.DIRECTIONALITY_RIGHT_TO_LEFT.toInt(),
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC.toInt(),
            -> return RearTextDirection.RTL
        }
        i += Character.charCount(codePoint)
    }
    return RearTextDirection.LTR
}

/**
 * Text-to-frames for rear panels: renders are already sized to the
 * actual panel (see [RearTextRasterMetrics]), so windowing, styling,
 * circular clipping and reading direction are decided here once,
 * instead of in the 25-row rasterizer, the frame builder and the
 * adapter separately. Segment panels use the logical 25x25 grid.
 */
internal object RearTextFrames {

    fun frames(
        style: RearTextStyle,
        source: List<List<Float>>,
        panelLength: Int = REAR_MATRIX_SIZE,
        direction: RearTextDirection = RearTextDirection.LTR,
    ): List<List<RearCell>> {
        val length = panelLength.takeIf { it > 0 } ?: REAR_MATRIX_SIZE
        val srcW = source.maxOfOrNull { it.size } ?: 0
        if (srcW == 0) return List(REAR_FRAME_COUNT) { emptyList() }

        // Text wider than the panel scrolls in every style: a static center
        // window would crop it to a couple of characters.
        val scrolling = style == RearTextStyle.SCROLL || srcW > length
        val frameCount = if (scrolling && srcW > length) {
            REAR_SCROLL_FRAME_COUNT
        } else {
            REAR_FRAME_COUNT
        }
        val maxOffset = max(0, srcW - length)
        val centerOffset = maxOffset / 2
        val center = (length - 1) / 2f
        val discRadius = length * 12.2f / REAR_MATRIX_SIZE

        return (0 until frameCount).map { fi ->
            val p = fi / frameCount.toFloat()
            val prog = fi / (frameCount - 1).toFloat()
            val offset = when {
                scrolling && srcW > length -> if (direction == RearTextDirection.RTL) {
                    // Start at the right edge (where RTL text begins) and
                    // travel back to the start of the source.
                    (maxOffset * (1f - prog)).roundToInt()
                } else {
                    (maxOffset * prog).roundToInt()
                }
                else -> centerOffset
            }
            val frame = mutableMapOf<Pair<Int, Int>, Float>()
            for (y in 0 until length) {
                for (x in 0 until length) {
                    val sx = offset + x
                    var v = source.getOrNull(y)?.getOrElse(sx) { 0f } ?: 0f
                    if (v <= 0f) continue
                    if (!scrolling) {
                        when (style) {
                            RearTextStyle.BLINK -> v *= if (p < 0.5f) 1f else 0.12f
                            RearTextStyle.REVEAL -> {
                                val travelled = if (direction == RearTextDirection.RTL) {
                                    length - 1 - x
                                } else {
                                    x
                                }
                                if (travelled > prog * (length - 1)) continue
                            }
                            else -> Unit
                        }
                    }
                    if (hypot(x - center, y - center) <= discRadius.toDouble()) {
                        val key = x to y
                        if (v > (frame[key] ?: 0f)) frame[key] = v
                    }
                }
            }
            frame.entries
                .map { (pos, v) -> RearCell(pos.first, pos.second, v) }
                .sortedWith(compareBy({ it.y }, { it.x }))
        }
    }
}
