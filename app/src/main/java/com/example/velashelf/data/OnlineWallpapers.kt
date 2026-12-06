package com.example.velashelf.data

import android.text.Html as AndroidHtml
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

/** A picture found online, with a line crediting where it came from. */
data class OnlinePicture(val url: String, val caption: String)

/** Finds wallpaper pictures from free, keyless sources. */
object OnlineWallpapers {
    private const val TAG = "OnlineWallpapers"

    suspend fun next(wallpaper: Wallpaper, subreddit: String): OnlinePicture? = withContext(Dispatchers.IO) {
        runCatching {
            when (wallpaper) {
                Wallpaper.DAILY -> pictureOfTheDay()
                Wallpaper.SUBREDDIT -> fromSubreddit(subreddit)
                else -> null
            }
        }.onFailure { Log.w(TAG, "fetch failed for $wallpaper", it) }.getOrNull()
    }

    /**
     * Wikimedia's featured picture. The first fetch of the day takes today's; later rotations
     * wander back through the last couple of months so there's always something new.
     */
    private var lastDailyDate: String? = null

    private fun pictureOfTheDay(): OnlinePicture? {
        val format = SimpleDateFormat("yyyy/MM/dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val today = format.format(Calendar.getInstance(format.timeZone).time)
        // Today's first; after that (or when today's is a portrait) earlier days at random.
        val tryToday = lastDailyDate != today
        for (attempt in 0 until 6) {
            val calendar = Calendar.getInstance(format.timeZone)
            if (!(tryToday && attempt == 0)) calendar.add(Calendar.DAY_OF_YEAR, -Random.nextInt(1, 90))
            val picture = featuredOn(format.format(calendar.time)) ?: continue
            lastDailyDate = today
            return picture
        }
        return null
    }

    private fun featuredOn(date: String): OnlinePicture? {
        val json = JSONObject(Http.getString("https://api.wikimedia.org/feed/v1/wikipedia/en/featured/$date"))
        val image = json.optJSONObject("image") ?: return null
        val full = image.optJSONObject("image") ?: return null
        val source = full.optString("source").ifBlank { return null }
        val width = full.optInt("width")
        val height = full.optInt("height")
        // Portrait pictures crop badly on a TV.
        if (height > width) return null
        val title = image.optJSONObject("description")?.optString("text")?.let { stripHtml(it) }
            ?: image.optString("title").removePrefix("File:").substringBeforeLast('.')
        val artist = image.optJSONObject("artist")?.optString("text")?.let { stripHtml(it) }.orEmpty()
        return OnlinePicture(
            url = commonsThumb(source, width),
            caption = listOf(title.take(90), artist.take(40).let { if (it.isBlank()) "" else "by $it" }, "Wikimedia Commons")
                .filter { it.isNotBlank() }.joinToString(" · "),
        )
    }

    /** Commons can scale on its server: ask for 1920px instead of the (often huge) original. */
    private fun commonsThumb(url: String, width: Int): String {
        // Links come with tracking parameters; the file path is all that matters.
        val source = url.substringBefore('?')
        if (width <= 1920 || !source.contains("/wikipedia/commons/")) return source
        val path = source.substringAfter("/wikipedia/commons/")
        val file = path.substringAfterLast('/')
        return "https://upload.wikimedia.org/wikipedia/commons/thumb/$path/1920px-$file"
    }

    private fun fromSubreddit(subreddit: String): OnlinePicture? {
        val sub = subreddit.trim().removePrefix("r/").removePrefix("/r/").ifBlank { "EarthPorn" }
        val path = "r/${URLEncoder.encode(sub, "UTF-8")}/top.json?t=week&limit=60&raw_json=1"
        val body = runCatching { Http.getString("https://www.reddit.com/$path") }
            .getOrElse { Http.getString("https://old.reddit.com/$path") }
        val children = JSONObject(body).getJSONObject("data").getJSONArray("children")
        val candidates = (0 until children.length()).mapNotNull { i ->
            val post = children.getJSONObject(i).optJSONObject("data") ?: return@mapNotNull null
            if (post.optBoolean("over_18")) return@mapNotNull null
            val source = post.optJSONObject("preview")?.optJSONArray("images")?.optJSONObject(0)?.optJSONObject("source")
                ?: return@mapNotNull null
            val w = source.optInt("width")
            val h = source.optInt("height")
            if (w < 1280 || w < h) return@mapNotNull null // landscape and big enough for a TV
            val url = post.optString("url").takeIf { it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".png") }
                ?: source.optString("url")
            OnlinePicture(url, "${post.optString("title").take(90)} · " + if (sub.equals("EarthPorn", ignoreCase = true)) "Reddit" else "r/$sub")
        }
        return candidates.randomOrNull()
    }

    @Suppress("DEPRECATION")
    private fun stripHtml(text: String): String = AndroidHtml.fromHtml(text).toString().trim()
}
