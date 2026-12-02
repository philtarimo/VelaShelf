package com.example.velashelf.data

import com.example.velashelf.BuildConfig

/**
 * VelaShelf's own TMDB proxy (server/tmdb-proxy, a Cloudflare Worker), which holds the TMDB token
 * so the app carries none. The app sends the proxy's password with each request; it's built into
 * the app scrambled (see build.gradle.kts) and unscrambled only when used.
 */
internal object TmdbProxy {
    // The same mask as in build.gradle.kts.
    private const val MASK = "VelaShelf/tv-shelf/2026"

    val url: String get() = BuildConfig.TMDB_PROXY_URL

    val key: String by lazy {
        BuildConfig.TMDB_PROXY_KEY_X.chunked(2).mapIndexed { i, hex ->
            (hex.toInt(16) xor MASK[i % MASK.length].code).toChar()
        }.joinToString("")
    }

    /** Whether this build knows the proxy; without it "Popular on …" stays hidden. */
    val available: Boolean get() = BuildConfig.TMDB_PROXY_URL.isNotEmpty() && BuildConfig.TMDB_PROXY_KEY_X.isNotEmpty()
}
