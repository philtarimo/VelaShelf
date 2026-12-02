package com.example.velashelf.data

import com.example.velashelf.BuildConfig

/**
 * The TMDB key, unscrambled only when it's used. It's built into the app scrambled (see
 * build.gradle.kts) so it doesn't sit in the APK as plain text. A deterrent, not a lock.
 */
internal object TmdbKey {
    // The same mask as in build.gradle.kts.
    private const val MASK = "VelaShelf/tv-shelf/2026"

    val value: String by lazy {
        BuildConfig.TMDB_KEY_X.chunked(2).mapIndexed { i, hex ->
            (hex.toInt(16) xor MASK[i % MASK.length].code).toChar()
        }.joinToString("")
    }

    /** Whether this build has a key at all; without one "Popular on …" stays hidden. */
    val available: Boolean get() = BuildConfig.TMDB_KEY_X.isNotEmpty()
}
