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
 * The Glyph panel module: one owner for device registry/selection, the
 * shared connect scaffolding, and panel-kind registration — behind the
 * existing [RearPanelPort] seam. The matrix and segment adapters keep
 * only their SDK calls. Selection precedence and frame downsampling
 * are pure functions in main ([selectGlyphPanelKind],
 * [GlyphFrameMapping]) so they are JVM-testable; this file owns only
 * the SDK probes and registrations, from the single device table below
 * (previously restated in supported-check and register code alike).
 *
 * Compiled only when app/libs/glyph-matrix-sdk-2.0.aar is present at
 * build time; the src/noglyph stub replaces it otherwise.
 */
internal object GlyphPanels {

    /** Device matrix length (25 on Phone (3), 13 on Phone (4a) Pro), probed once. */
    private val cachedMatrixLength: Int by lazy { probeMatrixLength() }

    fun matrixLength(): Int = cachedMatrixLength

    private fun probeMatrixLength(): Int = runCatching {
        if (Build.VERSION.SDK_INT < 33) 0 else Common.getDeviceMatrixLength()
    }.getOrElse {
        Log.w(GLYPH_TAG, "glyph matrix check failed", it)
        0
    }

    fun isKnownSegmentDevice(): Boolean = runCatching {
        SEGMENT_DEVICES.any { it.predicate() }
    }.getOrElse {
        Log.w(GLYPH_TAG, "glyph segment check failed", it)
        false
    }

    fun isNothingBrand(): Boolean =
        Build.MANUFACTURER.equals("Nothing", ignoreCase = true) ||
            Build.BRAND.equals("Nothing", ignoreCase = true)

    fun kind(): GlyphPanelKind =
        selectGlyphPanelKind(matrixLength(), isKnownSegmentDevice(), isNothingBrand())

    /** Matrix registration, in preference order, short-circuiting on success. */
    fun registerMatrix(mgr: GlyphMatrixManager): Boolean =
        MATRIX_DEVICE_IDS.any { mgr.register(it) }

    /**
     * Device-specific segment registration for the matched model, or
     * false when the model is unrecognised (caller falls back to plain
     * register()).
     */
    fun registerSegment(mgr: GlyphManager): Boolean {
        val device = SEGMENT_DEVICES.firstOrNull { it.predicate() } ?: return false
        return mgr.register(device.deviceId)
    }

    private data class SegmentDevice(val predicate: () -> Boolean, val deviceId: String)

    /** The one segment device table: supported-check and registration both read it. */
    private val SEGMENT_DEVICES = listOf(
        SegmentDevice({ Common.is20111() }, Glyph.DEVICE_20111),
        SegmentDevice({ Common.is22111() }, Glyph.DEVICE_22111),
        SegmentDevice({ Common.is23111() }, Glyph.DEVICE_23111),
        SegmentDevice({ Common.is23113() }, Glyph.DEVICE_23113),
        SegmentDevice({ Common.is24111() }, Glyph.DEVICE_24111),
        SegmentDevice({ Common.is25111() }, Glyph.DEVICE_25111),
    )

    private val MATRIX_DEVICE_IDS = listOf(Glyph.DEVICE_23112, Glyph.DEVICE_25111p)
}

/** Panel kind for this device; drives [BackMatrixDisplay]'s supported gate. */
internal fun glyphPanelKind(): GlyphPanelKind = GlyphPanels.kind()

internal fun glyphMatrixSupported(): Boolean = GlyphPanels.kind() == GlyphPanelKind.MATRIX

internal fun glyphSegmentSupported(): Boolean = GlyphPanels.kind() == GlyphPanelKind.SEGMENT

/**
 * Matrix length for text rendering: the actual panel length where one
 * exists, else the logical 25x25 grid segment frames are authored on.
 */
internal fun glyphMatrixLength(): Int =
    GlyphPanels.matrixLength().takeIf { it > 0 } ?: REAR_MATRIX_SIZE

/** Picks the panel implementation for this device: matrix where present, segments otherwise. */
internal fun createRearPanel(context: Context): RearPanelPort = when (GlyphPanels.kind()) {
    GlyphPanelKind.MATRIX -> GlyphPanelAdapter(context)
    else -> SegmentGlyphPanelAdapter(context)
}

/**
 * Shared connect scaffolding for both panel kinds: enqueue-once guard,
 * SDK gate, init callback, register attempt, failure cleanup. The two
 * adapters supply only their gate, manager init and registration.
 * Failure contract is uniform: a failed/unavailable connect discards
 * the pending animation via [GlyphConnectState.onFailure].
 */
internal abstract class BaseGlyphPanelAdapter : RearPanelPort {

    protected val connectState = GlyphConnectState()

    /** SDK/version gate evaluated inside the connect try block. */
    protected abstract fun gate(): Boolean

    protected abstract fun gateLog(): String

    protected abstract fun unavailableLog(): String

    /** Creates the SDK manager and inits it; [onReady] receives the registration result. */
    protected abstract fun initManager(onReady: (Boolean) -> Unit)

    protected abstract fun clearManager()

    protected fun failConnection() {
        connectState.onFailure()
        clearManager()
    }

    override fun connect(onConnected: () -> Unit) {
        if (!connectState.enqueue(onConnected)) return
        try {
            if (!gate()) {
                Log.d(GLYPH_TAG, gateLog())
                connectState.onFailure()
                return
            }
            initManager { registered ->
                if (registered) {
                    connectState.onConnectedSuccess()
                } else {
                    failConnection()
                }
            }
        } catch (t: Throwable) {
            Log.w(GLYPH_TAG, unavailableLog(), t)
            failConnection()
        }
    }
}

/**
 * Production [RearPanelPort] for Glyph Matrix devices (any panel size:
 * 25x25 on Phone (3), 13x13 on Phone (4a) Pro — frames are authored at
 * 25x25 and downsampled by [GlyphFrameMapping]).
 */
internal class GlyphPanelAdapter(context: Context) : BaseGlyphPanelAdapter() {

    private val appContext: Context = context.applicationContext
    private var manager: GlyphMatrixManager? = null
    private var reusableBitmap: Bitmap? = null
    private var pixelBuffer = IntArray(0)

    override fun gate(): Boolean = GlyphPanels.matrixLength() > 0

    override fun gateLog(): String =
        "no glyph matrix on this device (length=${GlyphPanels.matrixLength()})"

    override fun unavailableLog(): String = "rear matrix unavailable"

    override fun initManager(onReady: (Boolean) -> Unit) {
        val mgr = GlyphMatrixManager.getInstance(appContext)
        manager = mgr
        mgr.init(object : GlyphMatrixManager.Callback {
            override fun onServiceConnected(name: ComponentName?) {
                try {
                    val registered = GlyphPanels.registerMatrix(mgr)
                    Log.d(GLYPH_TAG, "glyph service connected, registered=$registered")
                    onReady(registered)
                } catch (t: Throwable) {
                    Log.w(GLYPH_TAG, "rear matrix register failed", t)
                    onReady(false)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) = failConnection()
        })
    }

    override fun clearManager() {
        manager = null
    }

    override fun showFrame(frame: List<RearCell>) {
        val mgr = manager ?: return
        val length = GlyphPanels.matrixLength().takeIf { it > 0 } ?: REAR_MATRIX_SIZE
        val cells = GlyphFrameMapping.downsample(frame, length)
        if (pixelBuffer.size != length * length) {
            pixelBuffer = IntArray(length * length)
        }
        // Reuse one bitmap + pixel buffer instead of allocating per frame.
        val bitmap = reusableBitmap?.takeIf { it.width == length && it.height == length }
            ?: Bitmap.createBitmap(length, length, Bitmap.Config.ARGB_8888)
                .also { reusableBitmap = it }
        pixelBuffer.fill(Color.BLACK)
        for (cell in cells) {
            if (cell.x in 0 until length && cell.y in 0 until length) {
                val g = (cell.intensity * 255).roundToInt().coerceIn(0, 255)
                pixelBuffer[cell.y * length + cell.x] = Color.rgb(g, g, g)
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
internal class SegmentGlyphPanelAdapter(context: Context) : BaseGlyphPanelAdapter() {

    private val appContext: Context = context.applicationContext
    private var manager: GlyphManager? = null

    override fun gate(): Boolean = Build.VERSION.SDK_INT >= 33

    override fun gateLog(): String = "glyph segments need SDK 33+"

    override fun unavailableLog(): String = "glyph segments unavailable"

    override fun initManager(onReady: (Boolean) -> Unit) {
        val mgr = GlyphManager.getInstance(appContext)
        manager = mgr
        mgr.init(object : GlyphManager.Callback {
            override fun onServiceConnected(name: ComponentName?) {
                try {
                    // Device-specific registration first (marks the adapted
                    // device for the frame builder), plain register() as
                    // fallback for anything unrecognised.
                    val registered = GlyphPanels.registerSegment(mgr) || mgr.register()
                    Log.d(GLYPH_TAG, "glyph segment service connected, registered=$registered")
                    onReady(registered)
                } catch (t: Throwable) {
                    Log.w(GLYPH_TAG, "glyph segment register failed", t)
                    onReady(false)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) = failConnection()
        })
    }

    override fun clearManager() {
        manager = null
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
