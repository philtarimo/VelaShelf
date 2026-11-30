package com.example.velashelf.data

import androidx.core.graphics.scale
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/**
 * Keeps private, downscaled copies of wallpaper pictures: the photo the user picked, and the
 * latest picture downloaded from an online source.
 */
class WallpaperStore(private val context: Context) {

    private val photoFile = File(context.filesDir, "wallpaper.jpg")
    private val onlineFile = File(context.filesDir, "wallpaper_online.jpg")
    private val videoFile = File(context.filesDir, "wallpaper_video")

    /**
     * Copies a picked video into app storage and returns a file:// URI for it, or null if it
     * can't be read or is larger than [MAX_VIDEO_BYTES]. Used when the TV only hands out one-off
     * access to the file, which would be gone after the next restart.
     */
    suspend fun importVideo(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = File(context.filesDir, "wallpaper_video.tmp")
            var copied = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        copied += n
                        if (copied > MAX_VIDEO_BYTES) error("Video too large")
                        output.write(buffer, 0, n)
                    }
                }
            } ?: return@runCatching null
            if (videoFile.exists()) videoFile.delete()
            if (!tmp.renameTo(videoFile)) return@runCatching null
            // A new query string makes the URI change, so the wallpaper player reloads it.
            Uri.fromFile(videoFile).buildUpon().appendQueryParameter("v", System.currentTimeMillis().toString()).build().toString()
        }.getOrElse {
            Log.w(TAG, "video import failed", it)
            File(context.filesDir, "wallpaper_video.tmp").delete()
            null
        }
    }

    /** Copies [uri] into app storage (at most 1920px wide). Returns false if it can't be read. */
    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            // Cameras store photos sideways plus a rotation tag; apply it so the wallpaper is upright.
            val degrees = rotationOf(uri)
            save(degrees, photoFile) { resolver.openInputStream(uri) }
        }.getOrElse {
            Log.w(TAG, "wallpaper import failed", it)
            false
        }
    }

    /** Downloads [url] as the online wallpaper. */
    suspend fun download(url: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = Http.getBytes(url)
            save(0, onlineFile) { bytes.inputStream() }
        }.getOrElse {
            Log.w(TAG, "wallpaper download failed: $url", it)
            false
        }
    }

    /** Decodes from [open] (called twice: bounds, then pixels), scales to MAX_WIDTH and saves. */
    private fun save(degrees: Int, target: File, open: () -> InputStream?): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
        val uprightWidth = if (degrees == 90 || degrees == 270) bounds.outHeight else bounds.outWidth
        // inSampleSize only halves, so decode at the smallest size still >= MAX_WIDTH wide…
        var sample = 1
        while (uprightWidth / (sample * 2) >= MAX_WIDTH) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = open()?.use { BitmapFactory.decodeStream(it, null, options) } ?: return false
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
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        if (target.exists()) target.delete()
        return tmp.renameTo(target)
    }

    /** Clockwise rotation the photo's EXIF tag asks for (0 when absent or unreadable). */
    private fun rotationOf(uri: Uri): Int {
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

    /**
     * Loads the picture for [wallpaper] ([Wallpaper.PHOTO] or an online source), softened by
     * [blur] (0-3). Blur is a cheap downscale-then-upscale, which looks like a gaussian at TV
     * distances and works on every Android version.
     */
    suspend fun load(wallpaper: Wallpaper, blur: Int): Bitmap? = withContext(Dispatchers.IO) {
        val file = if (wallpaper == Wallpaper.PHOTO) photoFile else onlineFile
        runCatching {
            if (!file.exists()) return@runCatching null
            val full = BitmapFactory.decodeFile(file.path) ?: return@runCatching null
            if (blur <= 0) return@runCatching full
            val factor = when (blur) { 1 -> 12; 2 -> 24; else -> 48 }
            val small = full.scale((full.width / factor).coerceAtLeast(2), (full.height / factor).coerceAtLeast(2))
            val soft = small.scale(full.width / 2, full.height / 2)
            small.recycle()
            full.recycle()
            soft
        }.getOrNull()
    }

    private companion object {
        const val TAG = "WallpaperStore"
        const val MAX_WIDTH = 1920
        const val MAX_VIDEO_BYTES = 400L * 1024 * 1024
    }
}
