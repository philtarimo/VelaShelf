package com.example.velashelf.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** A series or film, from TMDB. */
data class Title(
    val tmdbId: Long,
    val series: Boolean,
    val name: String,
    val year: String? = null,
    val overview: String? = null,
    /** A wide still, when TMDB has one. */
    val backdrop: String? = null,
    val poster: String? = null,
) {
    val kind: String get() = if (series) "tv" else "movie"

    /** The same id a [MediaItem] made from this title carries. */
    val key: String get() = "tmdb:$kind:$tmdbId"

    val image: String? get() = backdrop ?: poster

    /** "Series · 2024". */
    val meta: String get() = listOfNotNull(if (series) "Series" else "Film", year).joinToString(" · ")

    fun toMediaItem(packageName: String = "") = MediaItem(
        id = key,
        packageName = packageName,
        title = name,
        subtitle = meta,
        imageUri = image,
        intentUri = null,
        aspect = if (backdrop != null) 16f / 9f else 2f / 3f,
    )
}

/**
 * Series and films from TMDB, through VelaShelf's proxy: search, and which streaming services
 * carry a title in the viewer's country (data TMDB gets from JustWatch, credited where shown).
 * Only what was typed, the title's id and the country are sent; nothing about the viewer.
 */
object Titles {
    private const val TAG = "Titles"
    private const val MIN_VOTES = 10

    /** Titles seen lately (popular rows, searches), by [Title.key], so a card can open its page. */
    private val seen = ConcurrentHashMap<String, Title>()

    fun remember(title: Title) {
        seen[title.key] = title
    }

    fun find(key: String): Title? = seen[key]

    private val region: String get() = Locale.getDefault().country.ifBlank { "US" }
    private val language: String get() = URLEncoder.encode(Locale.getDefault().toLanguageTag(), "UTF-8")

    /** Series and films matching [query], most relevant first; empty when offline or unknown. */
    suspend fun search(query: String): List<Title> {
        val q = query.trim().take(64)
        if (q.length < 2 || !TmdbProxy.available) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching {
                val body = get("/3/search/multi?query=${URLEncoder.encode(q, "UTF-8")}&language=$language&page=1")
                val results = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
                val found = (0 until results.length()).mapNotNull { i ->
                    val o = results.optJSONObject(i) ?: return@mapNotNull null
                    val title = when (o.optString("media_type")) {
                        "tv" -> parse(o, series = true)
                        "movie" -> parse(o, series = false)
                        else -> null // people
                    }
                    title?.takeIf { it.image != null }?.let { it to o.optInt("vote_count") }
                }
                // Titles hardly anyone has heard of (a handful of votes on TMDB) only clutter the row
                // when any known one matches; with nothing better, they stay.
                val known = found.filter { it.second >= MIN_VOTES }
                known.ifEmpty { found }.map { it.first }.onEach(::remember)
            }.onFailure { Log.d(TAG, "search failed: ${it.message}") }.getOrDefault(emptyList())
        }
    }

    private class Providers(val at: Long, val ids: List<Int>)
    private val providers = ConcurrentHashMap<String, Providers>()

    /**
     * TMDB's ids for the services that carry [title] in the viewer's country, to stream with a
     * subscription, free or with ads (not to rent or buy); null if that couldn't be found out.
     */
    suspend fun providerIds(title: Title): List<Int>? {
        val key = "${title.key}/$region"
        providers[key]?.takeIf { System.currentTimeMillis() - it.at < 6 * 60 * 60_000L }?.let { return it.ids }
        if (!TmdbProxy.available) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val body = get("/3/${title.kind}/${title.tmdbId}/watch/providers")
                val here = JSONObject(body).optJSONObject("results")?.optJSONObject(region)
                val ids = listOf("flatrate", "free", "ads").flatMap { type ->
                    val list = here?.optJSONArray(type) ?: return@flatMap emptyList()
                    (0 until list.length()).mapNotNull { list.optJSONObject(it)?.optInt("provider_id")?.takeIf { id -> id > 0 } }
                }.distinct()
                providers[key] = Providers(System.currentTimeMillis(), ids)
                ids
            }.onFailure { Log.d(TAG, "providers failed: ${it.message}") }.getOrNull()
        }
    }

    internal fun parse(o: JSONObject, series: Boolean): Title? {
        val name = o.optString(if (series) "name" else "title").ifBlank { return null }
        return Title(
            tmdbId = o.optLong("id").takeIf { it > 0 } ?: return null,
            series = series,
            name = name,
            year = o.optString(if (series) "first_air_date" else "release_date").take(4).takeIf { it.length == 4 },
            overview = o.optString("overview").trim().ifBlank { null },
            backdrop = o.optString("backdrop_path").takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/w780$it" },
            poster = o.optString("poster_path").takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/w500$it" },
        )
    }

    private fun get(path: String): String =
        Http.getString("${TmdbProxy.url}$path", timeoutMs = 10000, maxBytes = 2 * 1024 * 1024, headers = mapOf("X-App-Key" to TmdbProxy.key))
}

/** A title the viewer saved, with the services that carried it then (as installed packages). */
data class WatchItem(val title: Title, val packages: Set<String>, val added: Long)
