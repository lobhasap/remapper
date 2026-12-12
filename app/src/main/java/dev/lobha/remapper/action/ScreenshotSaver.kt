package dev.lobha.remapper.action

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saves a captured screenshot where the stock screenshot tool would. */
object ScreenshotSaver {

    private const val TAG = "Remapper"

    /**
     * Writes [bitmap] to Pictures/Screenshots on the calling thread (call off
     * the main thread) and always recycles it. Failures are reported by toast,
     * never thrown: callers run inside accessibility callbacks where an
     * exception would crash the key service.
     */
    fun save(context: Context, bitmap: Bitmap) {
        val resolver = context.contentResolver
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val name = "Screenshot_$stamp.webp"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/webp")
            // Same folder and naming as the system screenshot tool, so it shows up
            // in the stock Screenshots collection.
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/Screenshots",
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri: Uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: run {
                toast(context, "Could not save screenshot")
                if (!bitmap.isRecycled) bitmap.recycle()
                return
            }
        try {
            val written = resolver.openOutputStream(uri)?.use { stream ->
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, stream)
            } ?: false
            if (!written) throw IOException("screenshot compression failed")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            toast(context, "Screenshot saved")
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            Log.w(TAG, "screenshot save failed", t)
            toast(context, "Could not save screenshot")
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun toast(context: Context, message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}
