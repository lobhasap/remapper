package dev.lobha.remapper.service

import android.content.Context
import android.util.Log

private const val GLYPH_TAG = "BackMatrix"

/**
 * Stub used when app/libs/glyph-matrix-sdk-2.0.aar is absent at build time:
 * the Nothing GDK binary is not redistributed with this repo, so the rear
 * matrix simply stays disabled. Compiled instead of the src/glyph adapter.
 */
internal fun glyphMatrixSupported(): Boolean {
    Log.d(GLYPH_TAG, "glyph SDK not bundled (app/libs/glyph-matrix-sdk-2.0.aar missing); rear matrix disabled")
    return false
}

internal fun glyphSegmentSupported(): Boolean = false

internal fun glyphPanelKind(): GlyphPanelKind = GlyphPanelKind.NONE

/** Logical text grid when the SDK is absent (rear stays disabled anyway). */
internal fun glyphMatrixLength(): Int = REAR_MATRIX_SIZE

internal fun createRearPanel(context: Context): RearPanelPort = GlyphPanelAdapter(context)

/** No-op [RearPanelPort] stand-in; see [glyphMatrixSupported]. */
internal class GlyphPanelAdapter(context: Context) : RearPanelPort {

    override fun connect(onConnected: () -> Unit) {
        Log.d(GLYPH_TAG, "glyph SDK not bundled; rear panel unavailable")
    }

    override fun showFrame(frame: List<RearCell>) = Unit

    override fun close() = Unit
}
