package dev.lobha.remapper.service

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphMatrixFrame
import com.nothing.ketchum.GlyphMatrixManager
import com.nothing.ketchum.GlyphMatrixObject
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
 * Entry point for rear Glyph Matrix flashes. Playback, gating and the frame
 * loop live in [RearPanelPlayer] behind panel/scheduler seams; this object is
 * the production adapter wiring (Glyph SDK panel, Handler scheduler, live
 * gate snapshot from Config + BatteryStatus + clock) and the historical
 * call surface for services and UI. No-op on devices without a 25x25 matrix.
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
                panel = GlyphPanelAdapter(app),
                scheduler = HandlerRearScheduler,
                gate = { gateSnapshot(app) },
                log = { Log.d(TAG, it) },
            )
            playerInstance = created
            return created
        }
    }

    private fun supported(app: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val length = Common.getDeviceMatrixLength()
        if (length != REAR_MATRIX_SIZE) {
            Log.d(TAG, "no 25x25 glyph matrix on this device (length=$length)")
            return false
        }
        return true
    }

    private fun gateSnapshot(app: Context): RearGateSnapshot {
        val settings = Config(app).settings()
        return RearGateSnapshot(
            batteryPaused = BatteryPolicy.paused(
                settings,
                BatteryStatus.levelPercent(app),
                BatteryStatus.saverOn(app),
            ),
            scheduleBlocked = !rearScheduleAllowed(settings, nowMinutes()),
            toggledOff = !settings.rearMatrixDisplay,
        )
    }

    private fun nowMinutes(): Int {
        val now = Calendar.getInstance()
        return now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    }

    /** Plays [identity]'s locked animation when the rear-matrix setting is on and the battery guard is not pausing. Key/gesture fires only. */
    fun onTrigger(context: Context, identity: TriggerIdentity) {
        if (identity !is TriggerIdentity.Fired) return
        val app = context.applicationContext
        val settings = Config(app).settings()
        val level = BatteryStatus.levelPercent(app)
        val saver = BatteryStatus.saverOn(app)
        if (!rearBatteryAllowed(settings, level, saver)) {
            Log.d(TAG, "blocked rear=${settings.rearMatrixDisplay} level=$level saver=$saver")
            return
        }
        if (!rearScheduleAllowed(settings, nowMinutes())) {
            Log.d(TAG, "blocked by rear schedule start=${settings.rearStartMinutes} end=${settings.rearEndMinutes}")
            return
        }
        if (!supported(app)) return
        val frames = RearAnimations.framesFor(identity.trigger)
        handler.post { player(app).show(frames, RearPlayMode.AUTOMATIC) }
    }

    /** Plays the double-press animation once, for checking the panel works. Ignores the toggle, respects the battery guard. */
    fun preview(context: Context) {
        val app = context.applicationContext
        if (!supported(app)) return
        val frames = RearAnimations.framesFor(Trigger.KEY_DOUBLE)
        handler.post { player(app).show(frames, RearPlayMode.PREVIEW) }
    }

    /**
     * Plays a completed custom sequence's rear animation: its text in the chosen
     * style, or the double-press animation when no text was set. Gated by the
     * rear toggle, battery guard and daily schedule like automatic flashes.
     */
    fun showCustom(context: Context, seq: CustomSequence) {
        val app = context.applicationContext
        val settings = Config(app).settings()
        val level = BatteryStatus.levelPercent(app)
        val saver = BatteryStatus.saverOn(app)
        if (!rearBatteryAllowed(settings, level, saver)) {
            Log.d(TAG, "custom blocked rear=${settings.rearMatrixDisplay} level=$level saver=$saver")
            return
        }
        if (!rearScheduleAllowed(settings, nowMinutes())) {
            Log.d(TAG, "custom blocked by rear schedule")
            return
        }
        if (!supported(app)) return
        val frames = if (seq.rearText.isBlank()) {
            RearAnimations.framesFor(Trigger.KEY_DOUBLE)
        } else {
            RearAnimations.customTextFrames(seq.rearStyle, renderTextSource(seq.rearText))
        }
        handler.post { player(app).show(frames, RearPlayMode.AUTOMATIC) }
    }

    /** Renders [text] into a 25-row intensity grid (white text, alpha = coverage). */
    private fun renderTextSource(text: String): List<List<Float>> {
        val paint = Paint().apply {
            color = Color.WHITE
            textSize = 19f
            isAntiAlias = true
        }
        val width = maxOf(REAR_MATRIX_SIZE, (paint.measureText(text) + 4).roundToInt())
        val bitmap = Bitmap.createBitmap(width, REAR_MATRIX_SIZE, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawText(text, 2f, 19f, paint)
        return (0 until REAR_MATRIX_SIZE).map { y ->
            (0 until width).map { x -> Color.alpha(bitmap.getPixel(x, y)) / 255f }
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

/** Production [RearPanelPort]: Nothing GDK app-mode over the Glyph service binder. */
private class GlyphPanelAdapter(context: Context) : RearPanelPort {

    private val appContext: Context = context.applicationContext
    private var manager: GlyphMatrixManager? = null
    private var connected = false
    private val pendingCallbacks = mutableListOf<() -> Unit>()

    override fun connect(onConnected: () -> Unit) {
        if (connected) {
            onConnected()
            return
        }
        pendingCallbacks += onConnected
        if (manager != null) return
        try {
            if (Build.VERSION.SDK_INT < 33) {
                Log.d(TAG, "rear matrix needs SDK 33+")
                pendingCallbacks.clear()
                return
            }
            val length = Common.getDeviceMatrixLength()
            if (length != REAR_MATRIX_SIZE) {
                Log.d(TAG, "no 25x25 glyph matrix on this device (length=$length)")
                pendingCallbacks.clear()
                return
            }
            val mgr = GlyphMatrixManager.getInstance(appContext)
            manager = mgr
            mgr.init(object : GlyphMatrixManager.Callback {
                override fun onServiceConnected(name: ComponentName?) {
                    try {
                        val registered = mgr.register(Glyph.DEVICE_23112)
                        connected = registered
                        Log.d(TAG, "glyph service connected, registered=$registered")
                        if (registered) {
                            val callbacks = pendingCallbacks.toList()
                            pendingCallbacks.clear()
                            callbacks.forEach { it() }
                        }
                    } catch (t: Throwable) {
                        connected = false
                        Log.w(TAG, "rear matrix register failed", t)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    connected = false
                }
            })
        } catch (t: Throwable) {
            Log.w(TAG, "rear matrix unavailable", t)
            pendingCallbacks.clear()
        }
    }

    override fun showFrame(frame: List<RearCell>) {
        val mgr = manager ?: throw IllegalStateException("glyph manager not initialized")
        val bitmap = Bitmap.createBitmap(REAR_MATRIX_SIZE, REAR_MATRIX_SIZE, Bitmap.Config.ARGB_8888)
        for (cell in frame) {
            if (cell.x in 0 until REAR_MATRIX_SIZE && cell.y in 0 until REAR_MATRIX_SIZE) {
                val g = (cell.intensity * 255).roundToInt().coerceIn(0, 255)
                bitmap.setPixel(cell.x, cell.y, Color.rgb(g, g, g))
            }
        }
        val obj = GlyphMatrixObject.Builder()
            .setImageSource(bitmap)
            .setScale(100)
            .setOrientation(0)
            .setPosition(0, 0)
            .setBrightness(255)
            .build()
        val glyphFrame = GlyphMatrixFrame.Builder().addTop(obj).build(appContext)
        mgr.setAppMatrixFrame(glyphFrame)
    }

    override fun close() {
        manager?.closeAppMatrix()
    }
}
