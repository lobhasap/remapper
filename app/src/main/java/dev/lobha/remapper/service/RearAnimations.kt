package dev.lobha.remapper.service

import dev.lobha.remapper.RearTextStyle
import dev.lobha.remapper.Trigger
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Rear Glyph Matrix size on Phone (3): a 25x25 LED grid. */
internal const val REAR_MATRIX_SIZE = 25

internal const val REAR_FRAME_COUNT = 12

/** Frames for a long custom-text scroll: the traversal fits one 2 s show (110 ms/frame). */
internal const val REAR_SCROLL_FRAME_COUNT = 18

/** Light-segment count on non-matrix Glyph devices (channels A–E). */
internal const val SEGMENT_COUNT = 5

/** Minimum cell intensity for a segment band to count as lit. */
internal const val SEGMENT_INTENSITY_THRESHOLD = 0.35f

/** One lit rear-panel cell with a 0..1 intensity. */
internal data class RearCell(val x: Int, val y: Int, val intensity: Float)

private typealias Frame = MutableMap<Pair<Int, Int>, Float>

/**
 * The locked rear-panel animations: 12 frames per trigger on the 25x25 grid,
 * ported frame-for-frame from the approved previews. Pure Kotlin (no Android
 * types) so the shapes are JVM-testable.
 */
internal object RearAnimations {

    /**
     * Downsamples a 25x25 matrix frame onto the 5 light segments (channels
     * A–E) of non-matrix Glyph devices: a band is lit when any cell in its
     * vertical fifth reaches [SEGMENT_INTENSITY_THRESHOLD].
     */
    fun segmentChannelsForFrame(frame: List<RearCell>): Set<Int> {
        val lit = mutableSetOf<Int>()
        for (cell in frame) {
            if (cell.intensity >= SEGMENT_INTENSITY_THRESHOLD) {
                val band = (cell.x * SEGMENT_COUNT / REAR_MATRIX_SIZE)
                    .coerceIn(0, SEGMENT_COUNT - 1)
                lit += band
            }
        }
        return lit
    }

    // Locked animations are identical on every fire; build each trigger once.
    private val framesCacheLock = Any()
    private val framesCache = mutableMapOf<Trigger, List<List<RearCell>>>()

    fun framesFor(trigger: Trigger): List<List<RearCell>> = synchronized(framesCacheLock) {
        framesCache.getOrPut(trigger) {
            (0 until REAR_FRAME_COUNT).map { frameAt(trigger, it / REAR_FRAME_COUNT.toFloat()) }
        }
    }

    /**
     * Frames for custom rear text: [source] is a 25-row intensity grid (from
     * rendered text), windowed onto the panel per [style] — static centered,
     * scrolling across, blinking, or revealing left to right.
     */
    fun customTextFrames(style: RearTextStyle, source: List<List<Float>>): List<List<RearCell>> {
        val srcW = source.maxOfOrNull { it.size } ?: 0
        if (srcW == 0) return List(REAR_FRAME_COUNT) { emptyList() }
        // Text wider than the panel scrolls in every style: a static center
        // window would crop it to a couple of characters.
        val scrolling = style == RearTextStyle.SCROLL || srcW > REAR_MATRIX_SIZE
        val frameCount = if (scrolling && srcW > REAR_MATRIX_SIZE) {
            REAR_SCROLL_FRAME_COUNT
        } else {
            REAR_FRAME_COUNT
        }
        val centerOffset = max(0, (srcW - REAR_MATRIX_SIZE) / 2)
        return (0 until frameCount).map { fi ->
            val p = fi / frameCount.toFloat()
            val prog = fi / (frameCount - 1).toFloat()
            val offset = when {
                scrolling && srcW > REAR_MATRIX_SIZE ->
                    ((srcW - REAR_MATRIX_SIZE) * prog).roundToInt()
                else -> centerOffset
            }
            val frame = mutableMapOf<Pair<Int, Int>, Float>()
            for (y in 0 until REAR_MATRIX_SIZE) {
                for (x in 0 until REAR_MATRIX_SIZE) {
                    val sx = offset + x
                    var v = source.getOrNull(y)?.getOrElse(sx) { 0f } ?: 0f
                    if (v <= 0f) continue
                    if (!scrolling) {
                        when (style) {
                            RearTextStyle.BLINK -> v *= if (p < 0.5f) 1f else 0.12f
                            RearTextStyle.REVEAL -> if (x > prog * (REAR_MATRIX_SIZE - 1)) continue
                            else -> Unit
                        }
                    }
                    put(frame, x.toFloat(), y.toFloat(), v)
                }
            }
            frame.toCells()
        }
    }

    private fun frameAt(trigger: Trigger, p: Float): List<RearCell> {
        val frame = mutableMapOf<Pair<Int, Int>, Float>()
        when (trigger) {
            Trigger.KEY_SINGLE -> single(frame, p)
            Trigger.KEY_DOUBLE -> countEchoes(frame, p, listOf(9, 15))
            Trigger.KEY_TRIPLE -> countEchoes(frame, p, listOf(6, 12, 18))
            Trigger.KEY_LONG -> longHold(frame, p)
            Trigger.GESTURE_CHOP -> boltFlicker(frame, p)
            Trigger.GESTURE_TWIST -> infinityDrawOn(frame, p)
            Trigger.GESTURE_FLIP -> flipMeter(frame, p)
        }
        return frame.toCells()
    }

    private fun Frame.toCells(): List<RearCell> =
        entries
            .map { (pos, v) -> RearCell(pos.first, pos.second, v) }
            .sortedWith(compareBy({ it.y }, { it.x }))

    // Single: centered count + ghost (main counts in, ghost joins on beat 2).
    private fun single(s: Frame, p: Float) {
        circle(s, 10f, 12f, 2.1f, 0.95f)
        if (p >= 0.5f) circle(s, 13.2f, 12f, 1.4f, 0.4f)
    }

    // Double/triple: dots count in one by one, each with its echo ghost.
    private fun countEchoes(s: Frame, p: Float, positions: List<Int>) {
        val n = 1 + min(positions.size - 1, (p * (positions.size + 0.2f)).toInt())
        for (i in 0 until n) {
            circle(s, positions[i].toFloat(), 12f, 2.1f, 0.95f)
            circle(s, positions[i] + 3.2f, 12f, 1.4f, 0.4f)
        }
    }

    // Long: slow count, then all held dots pulse together.
    private fun longHold(s: Frame, p: Float) {
        for ((i, cx) in listOf(6, 12, 18).withIndex()) {
            if (p >= 0.1f + i * 0.28f) {
                val v = if (p > 0.75f) 0.75f + 0.25f * sin(2 * PI * p).toFloat() else 0.95f
                circle(s, cx.toFloat(), 12f, 2.1f, v)
                circle(s, cx + 3.2f, 12f, 1.4f, 0.4f)
            }
        }
    }

    // Chop: lightning bolt strobing with two ghost bolts trailing right.
    private fun boltFlicker(s: Frame, p: Float) {
        val seq = floatArrayOf(1f, 0.25f, 1f, 0.55f, 1f, 0.35f, 0.9f, 0.5f, 1f, 0.7f, 1f, 0.85f)
        val v = seq[(p * REAR_FRAME_COUNT).toInt() % REAR_FRAME_COUNT]
        polygon(s, BOLT.map { (x, y) -> (x + 4) to y }, v * 0.22f)
        polygon(s, BOLT.map { (x, y) -> (x + 2) to y }, v * 0.45f)
        polygon(s, BOLT, v)
    }

    // Twist: figure-eight path drawing itself endlessly, head brightest.
    private fun infinityDrawOn(s: Frame, p: Float) {
        val points = 60
        val n = max(2, (p * points).toInt())
        for (i in 0 until n) {
            val t = i / points.toFloat()
            val a = t * 2 * PI.toFloat()
            val x = 12 + 8 * sin(a)
            val y = 12 + 4.5f * sin(a) * cos(a)
            val v = if (n > 1) 0.35f + 0.65f * (i / (n - 1).toFloat()) else 1f
            circle(s, x, y, 1.7f, v)
        }
    }

    // Flip: smooth meter inverted (top -> down) with ghost chevrons below.
    private fun flipMeter(s: Frame, p: Float) {
        for ((i, cy) in listOf(7, 12, 17).withIndex()) {
            val v = max(0.12f, min(1f, p * 3 - i))
            chevron(s, 12, cy, v)
            chevron(s, 12, cy + 3, v * 0.3f)
        }
    }

    private val BOLT = listOf(14 to 2, 6 to 13, 11 to 13, 9 to 22, 18 to 10, 13 to 10)

    private fun inDisc(x: Int, y: Int): Boolean = hypot((x - 12).toDouble(), (y - 12).toDouble()) <= 12.2

    private fun put(s: Frame, x: Float, y: Float, v: Float) {
        val xi = x.roundToInt()
        val yi = y.roundToInt()
        if (xi in 0 until REAR_MATRIX_SIZE && yi in 0 until REAR_MATRIX_SIZE && inDisc(xi, yi)) {
            val key = xi to yi
            if (v > (s[key] ?: 0f)) s[key] = v
        }
    }

    private fun circle(s: Frame, cx: Float, cy: Float, r: Float, v: Float) {
        for (y in 0 until REAR_MATRIX_SIZE) {
            for (x in 0 until REAR_MATRIX_SIZE) {
                if (hypot(x - cx, y - cy) <= r) put(s, x.toFloat(), y.toFloat(), v)
            }
        }
    }

    private fun line(s: Frame, p0: Pair<Float, Float>, p1: Pair<Float, Float>, v: Float) {
        val steps = (max(kotlin.math.abs(p1.first - p0.first), kotlin.math.abs(p1.second - p0.second)) * 2).toInt() + 1
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val x = p0.first + (p1.first - p0.first) * t
            val y = p0.second + (p1.second - p0.second) * t
            for (dy in -1..1) for (dx in -1..1) put(s, x + dx, y + dy, v)
        }
    }

    private fun chevron(s: Frame, cx: Int, cy: Int, v: Float) {
        val pts = listOf(
            (cx - 5).toFloat() to (cy - 3.5f),
            cx.toFloat() to (cy + 2.25f),
            (cx + 5).toFloat() to (cy - 3.5f),
        )
        line(s, pts[0], pts[1], v)
        line(s, pts[1], pts[2], v)
    }

    private fun polygon(s: Frame, pts: List<Pair<Int, Int>>, v: Float) {
        for (y in 0 until REAR_MATRIX_SIZE) {
            for (x in 0 until REAR_MATRIX_SIZE) {
                if (inside(x + 0.5, y + 0.5, pts)) put(s, x.toFloat(), y.toFloat(), v)
            }
        }
    }

    private fun inside(x: Double, y: Double, pts: List<Pair<Int, Int>>): Boolean {
        var inside = false
        var j = pts.size - 1
        for (i in pts.indices) {
            val (xi, yi) = pts[i]
            val (xj, yj) = pts[j]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) {
                inside = !inside
            }
            j = i
        }
        return inside
    }
}
