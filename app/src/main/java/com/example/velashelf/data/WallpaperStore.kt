package com.example.velashelf.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Keeps a private, downscaled copy of the photo the user picked as wallpaper. */
class WallpaperStore(private val context: Context) {

    private val file = File(context.filesDir, "wallpaper.jpg")

    /** Copies [uri] into app storage (at most ~1920px wide). Returns false if it can't be read. */
    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching false
            // Cameras store photos sideways plus a rotation tag; apply it so the wallpaper is upright.
            val degrees = rotationOf(uri)
            val uprightWidth = if (degrees == 90 || degrees == 270) bounds.outHeight else bounds.outWidth
            // inSampleSize only halves, so decode at the smallest size still >= MAX_WIDTH wide…
            var sample = 1
            while (uprightWidth / (sample * 2) >= MAX_WIDTH) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return@runCatching false
            // …then rotate and scale down to exactly MAX_WIDTH in one pass.
            val rotatedWidth = if (degrees == 90 || degrees == 270) decoded.height else decoded.width
            val scale = minOf(1f, MAX_WIDTH / rotatedWidth.toFloat())
            val bitmap = if (degrees == 0 && scale == 1f) decoded else {
                val matrix = Matrix().apply {
                    postRotate(degrees.toFloat())
                    postScale(scale, scale)
                }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                    .also { if (it !== decoded) decoded.recycle() }
            }
            val tmp = File(context.filesDir, "wallpaper.tmp")
            tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bitmap.recycle()
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        }.getOrElse {
            Log.w(TAG, "wallpaper import failed", it)
            false
        }
    }

    /** Clockwise rotation the photo's EXIF tag asks for (0 when absent or unreadable). */
    private fun rotationOf(uri: Uri): Int {
        if (Build.VERSION.SDK_INT < 24) return 0
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            }
        }.getOrNull() ?: 0
    }

    suspend fun load(): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            if (file.exists()) BitmapFactory.decodeFile(file.path)?.asImageBitmap() else null
        }.getOrNull()
    }

    private companion object {
        const val TAG = "WallpaperStore"
        const val MAX_WIDTH = 1920
    }
}
