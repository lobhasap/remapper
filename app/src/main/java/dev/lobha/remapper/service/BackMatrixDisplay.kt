package dev.lobha.remapper.service

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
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
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerIdentity
import kotlin.math.roundToInt

/**
 * Plays the locked rear-panel animations (see [RearAnimations]) on the Phone (3)
 * Glyph Matrix via Nothing's GDK app-mode API: frames are pushed with
 * `setAppMatrixFrame` only after the Glyph service connects and `register`
 * succeeds, looped for a short show time, then cleared with `closeAppMatrix`
 * so the panel does not stay lit. No-op on devices without a 25x25 matrix.
 * All manager work is marshaled to the main thread; failures are swallowed
 * so triggers never break.
 */
object BackMatrixDisplay {

    private const val TAG = "BackMatrix"
    private const val FRAME_MS = 110L
    private const val SHOW_MS = 2000L

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private var manager: GlyphMatrixManager? = null

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var connected = false

    @Volatile
    private var pendingFrames: List<List<RearCell>>? = null

    @Volatile
    private var pendingLabel: String = ""

    private var frameIndex = 0

    private val closeRunnable = Runnable { closeNow() }

    private val frameRunnable = object : Runnable {
        override fun run() {
            val frames = pendingFrames ?: return
            val mgr = manager ?: return
            val ctx = appContext ?: return
            try {
                renderFrame(ctx, mgr, frames[frameIndex % frames.size])
                frameIndex++
            } catch (t: Throwable) {
                Log.w(TAG, "rear matrix frame failed", t)
                pendingFrames = null
                return
            }
            handler.postDelayed(this, FRAME_MS)
        }
    }

    private val callback = object : GlyphMatrixManager.Callback {
        override fun onServiceConnected(name: ComponentName?) {
            val mgr = manager ?: return
            val ctx = appContext ?: return
            try {
                val registered = mgr.register(Glyph.DEVICE_23112)
                connected = registered
                Log.d(TAG, "glyph service connected, registered=$registered")
                if (registered) startPlayback(ctx, mgr)
            } catch (t: Throwable) {
                connected = false
                Log.w(TAG, "rear matrix register failed", t)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            connected = false
        }
    }

    /** Plays [identity]'s locked animation when the rear-matrix setting is on. Key/gesture fires only. */
    fun onTrigger(context: Context, identity: TriggerIdentity) {
        if (identity !is TriggerIdentity.Fired) return
        val app = context.applicationContext
        if (!Config(app).rearMatrixDisplay) return
        val frames = RearAnimations.framesFor(identity.trigger)
        handler.post { show(app, frames, identity.trigger.label) }
    }

    /** Plays the double-press animation once, for checking the panel works. Ignores the toggle. */
    fun preview(context: Context) {
        val app = context.applicationContext
        val frames = RearAnimations.framesFor(Trigger.KEY_DOUBLE)
        handler.post { show(app, frames, "preview double") }
    }

    private fun show(app: Context, frames: List<List<RearCell>>, label: String) {
        try {
            if (Build.VERSION.SDK_INT < 33) return
            val length = Common.getDeviceMatrixLength()
            if (length != REAR_MATRIX_SIZE) {
                Log.d(TAG, "no 25x25 glyph matrix on this device (length=$length)")
                return
            }
            appContext = app
            val mgr = manager ?: GlyphMatrixManager.getInstance(app).also {
                manager = it
                it.init(callback)
            }
            pendingFrames = frames
            pendingLabel = label
            frameIndex = 0
            if (connected) startPlayback(app, mgr)
            handler.removeCallbacks(closeRunnable)
            handler.postDelayed(closeRunnable, SHOW_MS)
        } catch (t: Throwable) {
            Log.w(TAG, "rear matrix unavailable", t)
        }
    }

    private fun startPlayback(ctx: Context, mgr: GlyphMatrixManager) {
        val frames = pendingFrames ?: return
        handler.removeCallbacks(frameRunnable)
        handler.removeCallbacks(closeRunnable)
        try {
            renderFrame(ctx, mgr, frames[0])
            frameIndex = 1
            Log.d(TAG, "show $pendingLabel frames=${frames.size} cells=${frames[0].size}")
        } catch (t: Throwable) {
            Log.w(TAG, "rear matrix show failed", t)
            pendingFrames = null
            return
        }
        handler.postDelayed(frameRunnable, FRAME_MS)
        handler.postDelayed(closeRunnable, SHOW_MS)
    }

    private fun renderFrame(ctx: Context, mgr: GlyphMatrixManager, frame: List<RearCell>) {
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
        val glyphFrame = GlyphMatrixFrame.Builder().addTop(obj).build(ctx)
        mgr.setAppMatrixFrame(glyphFrame)
    }

    private fun closeNow() {
        handler.removeCallbacks(frameRunnable)
        pendingFrames = null
        try {
            manager?.closeAppMatrix()
            Log.d(TAG, "cleared")
        } catch (t: Throwable) {
            Log.w(TAG, "rear matrix close failed", t)
        }
    }
}
