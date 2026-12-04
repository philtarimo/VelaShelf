package com.example.velashelf.data

import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/**
 * Ways to land on a title inside a streaming app rather than on its home screen. TMDB's data has
 * no link to the title in each service, so VelaShelf asks the app to search for it: first through
 * the app's own search link (the address its website uses, which most TV apps also open), then
 * through Android's standard search request. Whatever the app doesn't accept is skipped, and if
 * it accepts none of them the app simply opens.
 *
 * Which of these each app honours varies by app and version; they're tried in order and only one
 * the app has declared it can open is started.
 */
object DeepLinks {
    private val searchLinks = mapOf(
        "com.netflix.ninja" to "https://www.netflix.com/search?q=%s",
        "com.netflix.mediaclient" to "https://www.netflix.com/search?q=%s",
        "com.amazon.amazonvideo.livingroom" to "https://www.primevideo.com/search?phrase=%s",
        "com.amazon.avod.thirdpartyclient" to "https://www.primevideo.com/search?phrase=%s",
        "com.disney.disneyplus" to "https://www.disneyplus.com/search?q=%s",
        "com.hulu.livingroomplus" to "https://www.hulu.com/search?q=%s",
        "com.hulu.plus" to "https://www.hulu.com/search?q=%s",
        "com.wbd.stream" to "https://play.max.com/search?q=%s",
        "com.hbo.hbonow" to "https://play.max.com/search?q=%s",
        "com.apple.atve.androidtv.appletv" to "https://tv.apple.com/search?term=%s",
        "com.cbs.ott" to "https://www.paramountplus.com/search/?q=%s",
        "com.cbs.app" to "https://www.paramountplus.com/search/?q=%s",
        "com.peacocktv.peacockandroid" to "https://www.peacocktv.com/search?q=%s",
        "com.tubitv" to "https://tubitv.com/search/%s",
        "com.crunchyroll.crunchyroid" to "https://www.crunchyroll.com/search?q=%s",
    )

    /** The requests to try for [query] in [packageName], best first, that the app says it can open. */
    fun candidates(pm: PackageManager, packageName: String, query: String): List<Intent> {
        val encoded = Uri.encode(query)
        return listOfNotNull(
            searchLinks[packageName]?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it.format(encoded))) },
            Intent(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY, query),
        ).map { it.setPackage(packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            .filter { runCatching { pm.queryIntentActivities(it, 0).isNotEmpty() }.getOrDefault(false) }
    }
}
