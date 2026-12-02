package com.example.velashelf.data

import android.util.Log
import com.example.velashelf.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * "Popular on Netflix" and the like: what's trending on a streaming service in the viewer's
 * country, for the top shelf when that app has no shows of its own to offer.
 *
 * The data comes from TMDB (its free, non-commercial API; VelaShelf is free with no ads or
 * purchases), and which service carries what comes to TMDB from JustWatch. Both are credited
 * wherever it's shown. Nothing about the viewer is sent: only the service and the country.
 */
object PopularOn {
    private const val TAG = "PopularOn"

    /**
     * TMDB's watch-provider ids, by the app's package name (TV and phone builds of each). Some
     * services are listed more than once (a plan with ads, an old name, a second listing in some
     * countries), so all of a service's listings are asked for together, "|" meaning "or".
     */
    private val providerByPackage = mapOf(
        "com.netflix.ninja" to "8|1796",
        "com.netflix.mediaclient" to "8|1796",
        "com.amazon.amazonvideo.livingroom" to "9|119",
        "com.amazon.avod.thirdpartyclient" to "9|119",
        "com.disney.disneyplus" to "337",
        "com.hulu.livingroomplus" to "15",
        "com.hulu.plus" to "15",
        "com.wbd.stream" to "1899|384",
        "com.hbo.hbonow" to "1899|384",
        "com.apple.atve.androidtv.appletv" to "350",
        "com.cbs.ott" to "531",
        "com.cbs.app" to "531",
        "com.peacocktv.peacockandroid" to "386|387",
        "com.tubitv" to "73",
        "tv.pluto.android" to "300",
        "com.crunchyroll.crunchyroid" to "283",
    )

    private const val FRESH_MS = 6 * 60 * 60_000L
    private const val RETRY_MS = 30 * 60_000L
    private class Entry(val at: Long, val items: List<MediaItem>)
    private val cache = ConcurrentHashMap<String, Entry>()

    /** Whether "Popular on …" can be shown for this app at all. */
    fun supports(packageName: String): Boolean =
        BuildConfig.TMDB_API_KEY.isNotBlank() && packageName in providerByPackage

    /** What's popular on [packageName]'s service now, series and films mixed; empty if unknown. */
    suspend fun popular(packageName: String): List<MediaItem> {
        val provider = providerByPackage[packageName] ?: return emptyList()
        if (BuildConfig.TMDB_API_KEY.isBlank()) return emptyList()
        val region = Locale.getDefault().country.ifBlank { "US" }
        val key = "$provider/$region"
        cache[key]?.let { e ->
            val age = System.currentTimeMillis() - e.at
            if (age < (if (e.items.isEmpty()) RETRY_MS else FRESH_MS)) return e.items.map { it.copy(packageName = packageName) }
        }
        val items = withContext(Dispatchers.IO) {
            runCatching {
                val series = discover("tv", provider, region)
                val films = discover("movie", provider, region)
                // Alternate, so the row isn't all series or all films.
                (0 until maxOf(series.size, films.size)).flatMap { listOfNotNull(series.getOrNull(it), films.getOrNull(it)) }
                    .take(12)
            }.onFailure { Log.d(TAG, "popular on $provider failed: ${it.message?.replace(BuildConfig.TMDB_API_KEY, "…")}") }.getOrDefault(emptyList())
        }
        cache[key] = Entry(System.currentTimeMillis(), items)
        return items.map { it.copy(packageName = packageName) }
    }

    private fun discover(kind: String, provider: String, region: String): List<MediaItem> {
        val language = URLEncoder.encode(Locale.getDefault().toLanguageTag(), "UTF-8")
        val url = "https://api.themoviedb.org/3/discover/$kind?api_key=${BuildConfig.TMDB_API_KEY}" +
            "&with_watch_providers=${URLEncoder.encode(provider, "UTF-8")}&watch_region=$region&sort_by=popularity.desc" +
            "&include_adult=false&language=$language&page=1"
        val results = JSONObject(Http.getString(url, timeoutMs = 10000, maxBytes = 2 * 1024 * 1024)).optJSONArray("results")
            ?: return emptyList()
        val series = kind == "tv"
        return (0 until results.length()).mapNotNull { i ->
            val o = results.optJSONObject(i) ?: return@mapNotNull null
            val title = o.optString(if (series) "name" else "title").ifBlank { return@mapNotNull null }
            // A wide still suits the shelf; a poster if that's all there is.
            val backdrop = o.optString("backdrop_path").takeIf { it.startsWith("/") }
            val poster = o.optString("poster_path").takeIf { it.startsWith("/") }
            val year = o.optString(if (series) "first_air_date" else "release_date").take(4).takeIf { it.length == 4 }
            MediaItem(
                id = "tmdb:$kind:${o.optLong("id")}",
                packageName = "",
                title = title,
                subtitle = listOfNotNull(if (series) "Series" else "Film", year).joinToString(" · "),
                imageUri = backdrop?.let { "https://image.tmdb.org/t/p/w780$it" } ?: poster?.let { "https://image.tmdb.org/t/p/w500$it" },
                intentUri = null,
                aspect = if (backdrop != null) 16f / 9f else 2f / 3f,
            ).takeIf { it.imageUri != null }
        }
    }
}
