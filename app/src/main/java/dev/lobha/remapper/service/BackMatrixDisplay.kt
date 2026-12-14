package dev.lobha.remapper.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.util.Log
import dev.lobha.remapper.Config
import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerIdentity
import java.util.Calendar
import kotlin.math.roundToInt

private const val TAG = "BackMatrix"

/**
 * Rear panel gate: the toggle must be on AND the battery guard must not be
 * pausing (at/below the limit, or Battery Saver when that link is on).
 * Pure so the linkage is unit-tested.
 */
internal fun rearBatteryAllowed(settings: Settings, levelPercent: Int, saverOn: Boolean): Boolean =
    settings.rearMatrixDisplay && !BatteryPolicy.paused(settings, levelPercent, saverOn)

/**
 * Daily window gate for automatic rear flashes: when the schedule is off, any
 * time is allowed; equal start/end means always. Start after end is an
 * overnight window wrapping midnight. Start is inclusive, end exclusive.
 * Pure so the window logic is unit-tested.
 */
internal fun rearScheduleAllowed(settings: Settings, currentMinutes: Int): Boolean {
    if (!settings.rearScheduleEnabled) return true
    val start = settings.rearStartMinutes
    val end = settings.rearEndMinutes
    if (start == end) return true
    val now = currentMinutes.coerceIn(0, 1439)
    return if (start < end) now in start until end else now >= start || now < end
}

/**
 * The entry gate for automatic flashes, evaluated once from the firing
 * event's snapshot ([GuardSignals]): toggle + battery guard + daily
 * window. The player's per-frame re-check with live values remains the
 * dynamic gate (a flash already playing still clears mid-animation when
 * the battery drains into the limit); this entry decision only avoids
 * waking the panel pipeline for flashes that cannot show. Pure so the
 * linkage is unit-tested.
 */
internal fun rearEntryAllowed(
    settings: Settings,
    levelPercent: Int,
    saverOn: Boolean,
    currentMinutes: Int,
): Boolean =
    rearBatteryAllowed(settings, levelPercent, saverOn) &&
        rearScheduleAllowed(settings, currentMinutes)

/**
 * Entry point for rear Glyph Matrix flashes. Playback, gating and the
 * frame loop live in [RearPanelPlayer] behind panel/scheduler seams;
 * supported-check, entry gate and frame-source selection live in
 * [RearFlashEntry]; this object is the production adapter wiring
 * (Glyph SDK panel, Handler scheduler, live gate snapshot from
 * Config + guard-signal reader + clock, Bitmap text rasterizer) and the
 * historical call surface for services and UI. No-op on devices
 * without a rear Glyph panel.
 */
object BackMatrixDisplay {

    private val handler by lazy { Handler(Looper.getMainLooper()) }

    @Volatile
    private var playerInstance: RearPanelPlayer? = null

    private fun player(app: Context): RearPanelPlayer {
        playerInstance?.let { return it }
        synchronized(this) {
            playerInstance?.let { return it }
            val created = RearPanelPlayer(
                panel = createRearPanel(app),
                scheduler = HandlerRearScheduler,
                gate = { gateSnapshot(app) },
                log = { Log.d(TAG, it) },
            )
            playerInstance = created
            return created
        }
    }

    @Volatile
    private var entryInstance: RearFlashEntry? = null

    private fun entry(app: Context): RearFlashEntry {
        entryInstance?.let { return it }
        synchronized(this) {
            entryInstance?.let { return it }
            val created = RearFlashEntry(
                supportedPort = { glyphPanelKind() != GlyphPanelKind.NONE },
                nowMinutes = { nowMinutes() },
                renderText = { text, length -> renderTextSource(text, length) },
                play = { frames, mode -> handler.post { player(app).show(frames, mode) } },
                log = { Log.d(TAG, it) },
                panelLength = { glyphMatrixLength() },
            )
            entryInstance = created
            return created
        }
    }

    @Volatile
    private var sharedConfigInstance: Config? = null

    /** One shared Config for the per-frame gate checks (was rebuilt per frame). */
    private fun sharedConfig(app: Context): Config =
        sharedConfigInstance ?: synchronized(this) {
            sharedConfigInstance ?: Config(app).also { sharedConfigInstance = it }
        }

    private fun gateSnapshot(app: Context): RearGateSnapshot {
        val signals = GuardSignalReader.read(app, sharedConfig(app))
        val settings = signals.settings
        return RearGateSnapshot(
            batteryPaused = BatteryPolicy.paused(
                settings,
                signals.levelPercent,
                signals.saverOn,
            ),
            scheduleBlocked = !rearScheduleAllowed(settings, nowMinutes()),
            toggledOff = !settings.rearMatrixDisplay,
        )
    }

    private fun nowMinutes(): Int {
        val now = Calendar.getInstance()
        return now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    }

    /**
     * Plays [identity]'s locked animation when the rear-matrix setting is on
     * and the battery guard is not pausing. Key/gesture fires only. When
     * [publishContext] is present (the normal publish path) the entry gate
     * is decided from that event snapshot; without it (practice) the
     * player's live gate alone decides.
     */
    internal fun onTrigger(context: Context, identity: TriggerIdentity, publishContext: GuardSignals? = null) {
        entry(context.applicationContext).onTrigger(identity, publishContext)
    }

    /** Plays the double-press animation once, for checking the panel works. Ignores the toggle, respects the battery guard. */
    fun preview(context: Context) {
        entry(context.applicationContext).preview()
    }

    /**
     * Plays a completed custom sequence's rear animation: its text in the chosen
     * style, or the double-press animation when no text was set. Gated by the
     * rear toggle, battery guard and daily schedule like automatic flashes.
     */
    internal fun showCustom(context: Context, seq: CustomSequence, publishContext: GuardSignals? = null) {
        entry(context.applicationContext).showCustom(seq, publishContext)
    }

    /**
     * Renders [text] into a [panelLength]-row intensity grid sized by
     * [RearTextRasterMetrics] (white text, alpha = coverage). Bitmap is
     * only the pixel source here; panel sizing/direction live in
     * [RearTextFrames].
     */
    private fun renderTextSource(text: String, panelLength: Int): List<List<Float>> {
        val metrics = RearTextRasterMetrics.forPanelLength(panelLength)
        val paint = Paint().apply {
            color = Color.WHITE
            textSize = metrics.textSize
            isAntiAlias = true
        }
        val width = maxOf(
            metrics.panelLength,
            (paint.measureText(text) + metrics.horizontalPadding).roundToInt(),
        )
        val bitmap = Bitmap.createBitmap(width, metrics.height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawText(text, metrics.textX, metrics.baseline, paint)
        val pixels = IntArray(width * metrics.height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, metrics.height)
        return (0 until metrics.height).map { y ->
            (0 until width).map { x -> Color.alpha(pixels[y * width + x]) / 255f }
        }
    }
}

/** Real scheduler over a main-thread Handler. */
private object HandlerRearScheduler : RearScheduler {
    private val handler by lazy { Handler(Looper.getMainLooper()) }

    override fun postDelayed(action: Runnable, delayMs: Long) {
        handler.postDelayed(action, delayMs)
    }

    override fun removeCallbacks(action: Runnable) {
        handler.removeCallbacks(action)
    }
}
