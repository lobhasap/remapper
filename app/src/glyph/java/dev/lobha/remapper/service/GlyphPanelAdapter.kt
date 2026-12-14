package dev.lobha.remapper.service

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.util.Log
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphManager
import com.nothing.ketchum.GlyphMatrixFrame
import com.nothing.ketchum.GlyphMatrixManager
import com.nothing.ketchum.GlyphMatrixObject
import kotlin.math.roundToInt

private const val GLYPH_TAG = "BackMatrix"

/**
 * True on SDK 33+ devices with a Glyph Matrix of any size: 25x25 on
 * Phone (3) (DEVICE_23112), 13x13 on Phone (4a) Pro (DEVICE_25111p) —
 * frames are authored at 25x25 and downsampled by the matrix adapter.
 * Drives [BackMatrixDisplay]'s supported gate.
 */
internal fun glyphMatrixSupported(): Boolean = runCatching {
    if (Build.VERSION.SDK_INT < 33) return false
    val length = Common.getDeviceMatrixLength()
    if (length <= 0) {
        Log.d(GLYPH_TAG, "no glyph matrix on this device (length=$length)")
        return false
    }
    true
}.getOrElse {
    Log.w(GLYPH_TAG, "glyph matrix check failed", it)
    false
}

/**
 * True on segment-Glyph devices (Phone (1)/(2) series, (3a) and (4a) series):
 * no matrix, but the legacy channel lights exist. Detection is the SDK's
 * device-identity checks plus a Nothing-brand fallback for models newer
 * than the SDK's hardcoded list (e.g. (4a) series, whose codename the
 * bundled SDK predates): a Nothing-branded phone without a matrix is a
 * segment device until proven otherwise — registration failure downstream
 * just leaves the lights dark, never crashes. Safe on any phone: brand
 * checks are plain Build fields and every SDK call is guarded.
 */
internal fun glyphSegmentSupported(): Boolean = runCatching {
    Build.VERSION.SDK_INT >= 33 && !glyphMatrixSupported() &&
        (Common.is20111() || Common.is22111() || Common.is23111() || Common.is23113() ||
            Common.is24111() || Common.is25111() || isNothingBrand())
}.getOrElse {
    Log.w(GLYPH_TAG, "glyph segment check failed", it)
    false
}

private fun isNothingBrand(): Boolean =
    Build.MANUFACTURER.equals("Nothing", ignoreCase = true) ||
        Build.BRAND.equals("Nothing", ignoreCase = true)

/**
 * Registers the segment manager with the device-specific id where the SDK
 * knows the model (Phone (1)/(2)/(2a)/(3a)/(4a) series), which marks the
 * adapted device for the frame builder. False on anything unrecognised —
 * the caller falls back to plain register().
 */
private fun registerSegmentDevice(mgr: GlyphManager): Boolean = when {
    Common.is20111() -> mgr.register(Glyph.DEVICE_20111)
    Common.is22111() -> mgr.register(Glyph.DEVICE_22111)
    Common.is23111() -> mgr.register(Glyph.DEVICE_23111)
    Common.is23113() -> mgr.register(Glyph.DEVICE_23113)
    Common.is24111() -> mgr.register(Glyph.DEVICE_24111)
    Common.is25111() -> mgr.register(Glyph.DEVICE_25111)
    else -> false
}

/** Picks the panel implementation for this device: matrix (any size) where present, segments otherwise. */
internal fun createRearPanel(context: Context): RearPanelPort =
    if (glyphMatrixSupported()) GlyphPanelAdapter(context) else SegmentGlyphPanelAdapter(context)

/**
 * Production [RearPanelPort]: Nothing GDK app-mode over the Glyph service
 * binder. Compiled only when app/libs/glyph-matrix-sdk-2.0.aar is present at
 * build time; the src/noglyph stub replaces it otherwise.
 */
internal class GlyphPanelAdapter(context: Context) : RearPanelPort {

    private val appContext: Context = context.applicationContext
    private var manager: GlyphMatrixManager? = null
    private var reusableBitmap: Bitmap? = null
    private var pixelBuffer = IntArray(0)
    private var matrixLength: Int = 0
    private val connectState = GlyphConnectState()

    override fun connect(onConnected: () -> Unit) {
        if (!connectState.enqueue(onConnected)) return
        try {
            if (Build.VERSION.SDK_INT < 33) {
                Log.d(GLYPH_TAG, "rear matrix needs SDK 33+")
                connectState.onFailure()
                return
            }
            val length = Common.getDeviceMatrixLength()
            if (length <= 0) {
                Log.d(GLYPH_TAG, "no glyph matrix on this device (length=$length)")
                connectState.onFailure()
                return
            }
            matrixLength = length
            val mgr = GlyphMatrixManager.getInstance(appContext)
            manager = mgr
            mgr.init(object : GlyphMatrixManager.Callback {
                override fun onServiceConnected(name: ComponentName?) {
                    try {
                        // Phone (3) matrix first, then the other Glyph Matrix
                        // device id the SDK ships, for cross-device support.
                        val registered = mgr.register(Glyph.DEVICE_23112) ||
                            mgr.register(Glyph.DEVICE_25111p)
                        Log.d(GLYPH_TAG, "glyph service connected, registered=$registered")
                        if (registered) {
                            connectState.onConnectedSuccess()
                        } else {
                            // Dead manager: allow the next connect() to init again.
                            connectState.onFailure()
                            manager = null
                        }
                    } catch (t: Throwable) {
                        connectState.onFailure()
                        manager = null
                        Log.w(GLYPH_TAG, "rear matrix register failed", t)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    connectState.onFailure()
                    manager = null
                }
            })
        } catch (t: Throwable) {
            connectState.onFailure()
            manager = null
            Log.w(GLYPH_TAG, "rear matrix unavailable", t)
        }
    }

    override fun showFrame(frame: List<RearCell>) {
        val mgr = manager ?: throw IllegalStateException("glyph manager not initialized")
        // Frames are authored at 25x25; the panel may be smaller
        // (13x13 on Phone (4a) Pro) — downsample by block-max so thin
        // lines stay visible. Identity mapping at 25.
        val length = matrixLength.takeIf { it > 0 }
            ?: Common.getDeviceMatrixLength().takeIf { it > 0 }
            ?: REAR_MATRIX_SIZE
        if (pixelBuffer.size != length * length) {
            pixelBuffer = IntArray(length * length)
        }
        // Reuse one bitmap + pixel buffer instead of allocating per frame.
        val bitmap = reusableBitmap?.takeIf { it.width == length && it.height == length }
            ?: Bitmap.createBitmap(length, length, Bitmap.Config.ARGB_8888)
                .also { reusableBitmap = it }
        pixelBuffer.fill(Color.BLACK)
        for (cell in frame) {
            if (cell.x in 0 until REAR_MATRIX_SIZE && cell.y in 0 until REAR_MATRIX_SIZE) {
                val g = (cell.intensity * 255).roundToInt().coerceIn(0, 255)
                val ox = cell.x * length / REAR_MATRIX_SIZE
                val oy = cell.y * length / REAR_MATRIX_SIZE
                val index = oy * length + ox
                if ((pixelBuffer[index] and 0xFF) < g) {
                    pixelBuffer[index] = Color.rgb(g, g, g)
                }
            }
        }
        bitmap.setPixels(pixelBuffer, 0, length, 0, 0, length, length)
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

/**
 * [RearPanelPort] for non-matrix Glyph devices (Phone (1)/(2)/(2a), (3a) and
 * (4a) series): each matrix frame is downsampled to the five light segments
 * (channels A–E) via [RearAnimations.segmentChannelsForFrame] and flashed
 * through the legacy [GlyphManager] API. Best-effort by design — every SDK
 * call is guarded, failures just leave the lights dark.
 */
internal class SegmentGlyphPanelAdapter(context: Context) : RearPanelPort {

    private val appContext: Context = context.applicationContext
    private var manager: GlyphManager? = null
    private val connectState = GlyphConnectState()

    override fun connect(onConnected: () -> Unit) {
        if (!connectState.enqueue(onConnected)) return
        try {
            if (Build.VERSION.SDK_INT < 33) {
                Log.d(GLYPH_TAG, "glyph segments need SDK 33+")
                connectState.onFailure()
                return
            }
            val mgr = GlyphManager.getInstance(appContext)
            manager = mgr
            mgr.init(object : GlyphManager.Callback {
                override fun onServiceConnected(name: ComponentName?) {
                    try {
                        // Device-specific registration first (marks the adapted
                        // device for the frame builder), plain register() as
                        // fallback for anything unrecognised.
                        val registered = registerSegmentDevice(mgr) || mgr.register()
                        Log.d(GLYPH_TAG, "glyph segment service connected, registered=$registered")
                        if (registered) {
                            connectState.onConnectedSuccess()
                        } else {
                            connectState.onFailure()
                            manager = null
                        }
                    } catch (t: Throwable) {
                        connectState.onFailure()
                        manager = null
                        Log.w(GLYPH_TAG, "glyph segment register failed", t)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    connectState.onFailure()
                    manager = null
                }
            })
        } catch (t: Throwable) {
            connectState.onFailure()
            manager = null
            Log.w(GLYPH_TAG, "glyph segments unavailable", t)
        }
    }

    override fun showFrame(frame: List<RearCell>) {
        val mgr = manager ?: return
        try {
            val channels = RearAnimations.segmentChannelsForFrame(frame)
            if (channels.isEmpty()) {
                mgr.turnOff()
                return
            }
            val builder = mgr.getGlyphFrameBuilder()
            for (channel in channels) {
                when (channel) {
                    0 -> builder.buildChannelA()
                    1 -> builder.buildChannelB()
                    2 -> builder.buildChannelC()
                    3 -> builder.buildChannelD()
                    else -> builder.buildChannelE()
                }
            }
            mgr.toggle(builder.build())
        } catch (t: Throwable) {
            Log.w(GLYPH_TAG, "glyph segment frame failed", t)
        }
    }

    override fun close() {
        try {
            manager?.turnOff()
        } catch (_: Throwable) {
            // Lights already dark (or never registered): nothing to clean up.
        }
    }
}
