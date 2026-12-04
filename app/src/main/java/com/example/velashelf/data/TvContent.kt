package com.example.velashelf.data

import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A show, film or clip an app published to the TV. [aspect] is width / height. */
data class MediaItem(
    val id: String,
    val packageName: String,
    val title: String,
    val subtitle: String?,
    val imageUri: String?,
    val intentUri: String?,
    /** How far through it the viewer is, 0-1, when known. */
    val progress: Float? = null,
    val aspect: Float = 16f / 9f,
    /** A short tag over the picture, such as "New Episode". */
    val badge: String? = null,
)

/** A row of suggestions one app published (an Android TV "preview channel"). */
data class PicksChannel(val id: Long, val name: String, val packageName: String, val items: List<MediaItem>)

/** An HDMI (or other hardware) input on the TV. */
data class TvInput(val id: String, val label: String, val connected: Boolean)

data class TvContentState(
    val upNext: List<MediaItem> = emptyList(),
    val picks: List<PicksChannel> = emptyList(),
    val inputs: List<TvInput> = emptyList(),
    /** True when Up Next / Picks can't be read because the device shell isn't connected yet. */
    val needsShell: Boolean = false,
)

/**
 * Reads what apps have published to the TV's home screen (Android TV's Watch Next and preview
 * channels) and the hardware inputs.
 *
 * Android keeps other apps' Watch Next and channels private to the system launcher, but the
 * shell user may read them, so the content tables are queried with `content query` through
 * [DeviceShell] once the user has connected it.
 */
class TvContentRepository(private val context: Context, private val shell: DeviceShell) {

    suspend fun load(): TvContentState = withContext(Dispatchers.IO) {
        val inputs = inputs()
        if (!shell.approved) return@withContext TvContentState(inputs = inputs, needsShell = true)
        val upNext = upNext()
        val picks = picks()
        // The connection may have failed (and been forgotten) while loading.
        TvContentState(upNext = upNext, picks = picks, inputs = inputs, needsShell = !shell.approved)
    }

    private suspend fun upNext(): List<MediaItem> {
        val rows = query(
            "watch_next_program",
            listOf(
                "_id", "package_name", "title", "episode_title", "season_display_number",
                "episode_display_number", "poster_art_uri", "thumbnail_uri", "intent_uri",
                "last_playback_position_millis", "duration_millis", "poster_art_aspect_ratio",
                "thumbnail_aspect_ratio", "browsable", "last_engagement_time_utc_millis",
            ),
            sort = "last_engagement_time_utc_millis DESC",
        )
        return rows.filter { it["browsable"] != "0" }
            // One app can publish dozens; keep a few from each so the row stays varied.
            .groupBy { it["package_name"] }.values.flatMap { it.take(6) }
            .sortedByDescending { it["last_engagement_time_utc_millis"]?.toLongOrNull() ?: 0L }
            .take(20)
            .mapNotNull { row -> toItem(row, preferThumbnail = true) }
    }

    private suspend fun picks(): List<PicksChannel> {
        val channels = query(
            "channel",
            listOf("_id", "package_name", "display_name", "browsable", "type"),
        ).filter { it["type"] == PREVIEW_CHANNEL && it["browsable"] != "0" }
        if (channels.isEmpty()) return emptyList()
        val programs = query(
            "preview_program",
            listOf(
                "_id", "channel_id", "package_name", "title", "episode_title", "poster_art_uri",
                "thumbnail_uri", "intent_uri", "browsable", "weight", "poster_art_aspect_ratio",
                "thumbnail_aspect_ratio",
            ),
        ).filter { it["browsable"] != "0" }.groupBy { it["channel_id"] }
        return channels.mapNotNull { channel ->
            val id = channel["_id"]?.toLongOrNull() ?: return@mapNotNull null
            val items = programs[channel["_id"]].orEmpty()
                .sortedByDescending { it["weight"]?.toIntOrNull() ?: 0 }
                .take(15)
                .mapNotNull { toItem(it, preferThumbnail = false) }
            if (items.isEmpty()) return@mapNotNull null
            PicksChannel(id, channel["display_name"].orEmpty().ifBlank { appLabel(channel["package_name"]) }, channel["package_name"].orEmpty(), items)
        }.take(8)
    }

    private fun toItem(row: Map<String, String?>, preferThumbnail: Boolean): MediaItem? {
        val title = row["title"]?.takeIf { it.isNotBlank() } ?: return null
        val season = row["season_display_number"]
        val episode = row["episode_display_number"]
        val numbers = listOfNotNull(season?.let { "S$it" }, episode?.let { "E$it" }).joinToString(" ")
        val subtitle = listOf(numbers, row["episode_title"].orEmpty()).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null }
        val position = row["last_playback_position_millis"]?.toLongOrNull() ?: 0L
        val duration = row["duration_millis"]?.toLongOrNull() ?: 0L
        val thumb = row["thumbnail_uri"]
        val poster = row["poster_art_uri"]
        val useThumb = preferThumbnail && thumb != null || poster == null
        return MediaItem(
            id = "${row["package_name"]}#${row["_id"]}",
            packageName = row["package_name"].orEmpty(),
            title = title,
            subtitle = subtitle,
            imageUri = if (useThumb) thumb else poster,
            intentUri = row["intent_uri"],
            progress = if (position > 0 && duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else null,
            aspect = aspectOf(if (useThumb) row["thumbnail_aspect_ratio"] else row["poster_art_aspect_ratio"]),
        )
    }

    /** TvContract's aspect ratio constants → width / height. */
    private fun aspectOf(value: String?): Float = when (value?.toIntOrNull()) {
        1 -> 3f / 2f
        2 -> 4f / 3f
        3 -> 1f
        4 -> 2f / 3f
        5 -> 1f / 1.441f
        else -> 16f / 9f
    }

    /**
     * `content query` prints one line per row: "Row: N col=value, col=value, …". Values can contain
     * ", " themselves, so rows are split only where the next known column name begins.
     */
    private suspend fun query(table: String, columns: List<String>, sort: String? = null): List<Map<String, String?>> {
        val command = buildString {
            append("content query --uri content://android.media.tv/$table --projection ")
            append(columns.joinToString(":"))
            if (sort != null) append(" --sort \"$sort\"")
        }
        val result = shell.runIfApproved(command) ?: return emptyList()
        if (!result.ok) {
            Log.w(TAG, "query $table failed: ${result.output.take(200)}")
            return emptyList()
        }
        val splitter = Regex(", (?=(?:${columns.joinToString("|") { Regex.escape(it) }})=)")
        return result.output.lineSequence()
            .filter { it.startsWith("Row: ") }
            .map { line ->
                val body = line.substringAfter(' ').substringAfter(' ')
                body.split(splitter).associate { pair ->
                    val key = pair.substringBefore('=')
                    val value = pair.substringAfter('=', "")
                    key to value.takeIf { it != "NULL" && it.isNotEmpty() }
                }
            }.toList()
    }

    private fun appLabel(pkg: String?): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg.orEmpty(), 0)).toString()
    }.getOrDefault("Picks")

    private fun inputs(): List<TvInput> = runCatching {
        val manager = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager ?: return emptyList()
        manager.tvInputList
            .filter { it.isPassthroughInput && !it.isHidden(context) }
            .map { info ->
                TvInput(
                    id = info.id,
                    label = (info.loadCustomLabel(context) ?: info.loadLabel(context)).toString().ifBlank { inputTypeName(info.type) },
                    connected = manager.getInputState(info.id) == TvInputManager.INPUT_STATE_CONNECTED,
                )
            }
    }.onFailure { Log.w(TAG, "inputs failed", it) }.getOrDefault(emptyList())

    private fun inputTypeName(type: Int) = when (type) {
        TvInputInfo.TYPE_HDMI -> "HDMI"
        TvInputInfo.TYPE_COMPONENT -> "Component"
        TvInputInfo.TYPE_COMPOSITE -> "AV"
        TvInputInfo.TYPE_DISPLAY_PORT -> "DisplayPort"
        else -> "Input"
    }

    /**
     * The intent that plays [item] in its app (falling back to just opening the app). The link
     * comes from another app, so it may only open the app that published it: never a different
     * app (which would slip past a kids viewer's allowed apps) or VelaShelf's own screens.
     */
    fun intentFor(item: MediaItem): Intent? {
        val owner = item.packageName
        if (owner.isNotEmpty()) item.intentUri?.let { uri ->
            runCatching { Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) }.getOrNull()?.let { intent ->
                val target = intent.component?.packageName
                if (target == null || target == owner) {
                    intent.selector = null
                    intent.setPackage(owner)
                    // Never pass on access to VelaShelf's own files.
                    intent.flags = intent.flags and URI_GRANTS.inv()
                    return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                Log.w(TAG, "ignoring link from $owner that opens $target")
            }
        }
        val pm = context.packageManager
        return (pm.getLeanbackLaunchIntentForPackage(item.packageName) ?: pm.getLaunchIntentForPackage(item.packageName))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun intentFor(input: TvInput): Intent =
        Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(input.id))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private companion object {
        const val TAG = "TvContent"

        const val URI_GRANTS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

        // TvContract.Channels.TYPE_PREVIEW (API 26); the table only has such rows on Android 8+ anyway.
        const val PREVIEW_CHANNEL = "TYPE_PREVIEW"
    }
}
