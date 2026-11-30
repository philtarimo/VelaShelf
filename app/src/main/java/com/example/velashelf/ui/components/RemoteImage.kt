package com.example.velashelf.ui.components

import androidx.core.net.toUri
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.example.velashelf.data.DeviceShell
import com.example.velashelf.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads artwork published by other apps: http(s) URLs, or content:// URIs. Some apps only let the
 * system launcher open their content URIs; those are read through the device shell instead.
 */
object RemoteImages {
    private const val TAG = "RemoteImages"

    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    suspend fun load(context: Context, uri: String, maxWidth: Int = 640): ImageBitmap? {
        cache.get(uri)?.let { return it }
        return withContext(Dispatchers.IO) {
            val bytes = runCatching { bytesOf(context, uri) }
                .onFailure { Log.d(TAG, "load failed for $uri: ${it.message}") }
                .getOrNull() ?: return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return@withContext null
            bitmap.asImageBitmap().also { cache.put(uri, it) }
        }
    }

    private suspend fun bytesOf(context: Context, uri: String): ByteArray? {
        val parsed = uri.toUri()
        return when (parsed.scheme) {
            "http", "https" -> Http.getBytes(uri, maxBytes = 8 * 1024 * 1024)
            "content", "android.resource", "file" -> runCatching {
                context.contentResolver.openInputStream(parsed)?.use { it.readBytes() }
            }.getOrNull() ?: viaShell(context, uri)
            else -> null
        }
    }

    private suspend fun viaShell(context: Context, uri: String): ByteArray? {
        if (!uri.startsWith("content://")) return null
        val safe = uri.replace("'", "'\\''")
        val result = DeviceShell(context.applicationContext).runIfApproved("content read --uri '$safe' | base64") ?: return null
        if (!result.ok) return null
        return runCatching { Base64.decode(result.output, Base64.DEFAULT) }.getOrNull()?.takeIf { it.size > 64 }
    }
}

@Composable
fun RemoteImage(
    uri: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, uri) {
        value = uri?.let { RemoteImages.load(context, it) }
    }
    image?.let { Image(it, contentDescription, modifier, contentScale = contentScale) }
}
