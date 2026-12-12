package dev.lobha.remapper.service

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.util.Log
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphMatrixFrame
import com.nothing.ketchum.GlyphMatrixManager
import com.nothing.ketchum.GlyphMatrixObject
import kotlin.math.roundToInt

private const val GLYPH_TAG = "BackMatrix"

/** True on SDK 33+ devices with a 25x25 Glyph Matrix. Drives [BackMatrixDisplay]'s supported gate. */
internal fun glyphMatrixSupported(): Boolean {
    if (Build.VERSION.SDK_INT < 33) return false
    val length = Common.getDeviceMatrixLength()
    if (length != REAR_MATRIX_SIZE) {
        Log.d(GLYPH_TAG, "no 25x25 glyph matrix on this device (length=$length)")
        return false
    }
    return true
}

/**
 * Production [RearPanelPort]: Nothing GDK app-mode over the Glyph service
 * binder. Compiled only when app/libs/glyph-matrix-sdk-2.0.aar is present at
 * build time; the src/noglyph stub replaces it otherwise.
 */
internal class GlyphPanelAdapter(context: Context) : RearPanelPort {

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
                Log.d(GLYPH_TAG, "rear matrix needs SDK 33+")
                pendingCallbacks.clear()
                return
            }
            val length = Common.getDeviceMatrixLength()
            if (length != REAR_MATRIX_SIZE) {
                Log.d(GLYPH_TAG, "no 25x25 glyph matrix on this device (length=$length)")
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
                        Log.d(GLYPH_TAG, "glyph service connected, registered=$registered")
                        if (registered) {
                            val callbacks = pendingCallbacks.toList()
                            pendingCallbacks.clear()
                            callbacks.forEach { it() }
                        } else {
                            // Dead manager: allow the next connect() to init again.
                            manager = null
                            pendingCallbacks.clear()
                        }
                    } catch (t: Throwable) {
                        connected = false
                        manager = null
                        pendingCallbacks.clear()
                        Log.w(GLYPH_TAG, "rear matrix register failed", t)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    connected = false
                    manager = null
                    pendingCallbacks.clear()
                }
            })
        } catch (t: Throwable) {
            manager = null
            Log.w(GLYPH_TAG, "rear matrix unavailable", t)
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
