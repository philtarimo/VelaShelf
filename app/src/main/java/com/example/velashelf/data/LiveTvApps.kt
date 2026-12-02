package com.example.velashelf.data

import android.content.Context
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.util.Log

/**
 * Free live-TV apps installed on the TV (Pluto TV, Tubi, Plex, Haystack News…), for the top shelf
 * when there's no tuner or playlist: they're how most people watch live channels.
 *
 * Android keeps the channels these apps publish to itself, so VelaShelf offers the apps instead.
 * Found two ways: a list of well-known ones, and any app that registers a TV channel source with
 * Android (which needs no permission to see), so ones not on the list turn up too.
 */
object LiveTvApps {
    private val known = listOf(
        "tv.pluto.android",
        "com.tubitv",
        "com.plexapp.android",
        "com.haystack.android",
        "com.google.android.youtube.tvunplugged",
        "com.sling",
        "com.philo.philo",
        "com.samsung.android.tvplus",
        "com.xumo.xumo.tv",
    )

    /** The installed live-TV apps among [apps], well-known ones first. */
    fun find(context: Context, apps: List<LauncherApp>): List<LauncherApp> {
        val byPackage = apps.filter { it.isInstalledApp }.associateBy { it.packageName }
        val sources = runCatching {
            val manager = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
            manager?.tvInputList.orEmpty()
                .filter { !it.isPassthroughInput && it.type == TvInputInfo.TYPE_TUNER }
                .map { it.serviceInfo.packageName }
        }.onFailure { Log.d("LiveTvApps", "no TV inputs: ${it.message}") }.getOrDefault(emptyList())
        return (known + sources)
            .filter { it != context.packageName }
            .distinct()
            .mapNotNull { byPackage[it] }
    }
}
