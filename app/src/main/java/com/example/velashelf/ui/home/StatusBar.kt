package com.example.velashelf.ui.home

import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.animation.animateColorAsState
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.data.Profile
import com.example.velashelf.data.TopBarPosition
import com.example.velashelf.data.WeatherNow
import com.example.velashelf.glance.ConnectionInfo
import com.example.velashelf.glance.Game
import com.example.velashelf.glance.NowPlaying
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.components.focusStroke
import com.example.velashelf.ui.theme.FocusSurface
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.GlassPanel
import com.example.velashelf.ui.theme.GlassStroke
import com.example.velashelf.ui.theme.OnFocusSurface
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration.Companion.milliseconds

/** Live panels shown under the status row. Empty lists / nulls are simply left out. */
class GlanceStrip(
    val nowPlaying: NowPlaying? = null,
    val onPlayPause: () -> Unit = {},
    val games: List<Game> = emptyList(),
    val headlines: List<String> = emptyList(),
    val connection: ConnectionInfo? = null,
)

/** Colours for viewer avatars, indexed by [Profile.color]. */
internal val ProfileColors = listOf(
    Color(0xFF5B8DEF), Color(0xFFE5675F), Color(0xFF4DB38A), Color(0xFFE8A33D), Color(0xFFA070E0), Color(0xFF3FB6C9),
)

/** Home's top bar: weather, clock, Search, the viewer and Settings in one see-through pill, with any glances below. */
@Composable
fun StatusBar(
    onSettings: () -> Unit,
    onSearch: () -> Unit = {},
    modifier: Modifier = Modifier,
    showClock: Boolean = true,
    /** Hold the clock's place even while it's hidden (for a clock that fades in and out). */
    keepClockSpace: Boolean = false,
    weather: WeatherNow? = null,
    onWeather: () -> Unit = {},
    profile: Profile? = null,
    onProfile: () -> Unit = {},
    glances: GlanceStrip = GlanceStrip(),
    settingsFocus: FocusRequester? = null,
    position: TopBarPosition = TopBarPosition.RIGHT,
) {
    val clock = rememberClock()

    val align = when (position) {
        TopBarPosition.RIGHT -> Alignment.End
        TopBarPosition.CENTER -> Alignment.CenterHorizontally
        TopBarPosition.LEFT -> Alignment.Start
    }
    Column(modifier, horizontalAlignment = align) {
        // Barely there: a faint outline and a whisper of glass, so the wallpaper shows through. It grows
        // smoothly when weather is added, rather than jumping.
        Row(
            Modifier
                .animateContentSize(tween(300))
                .background(PillFill, PillShape)
                .border(1.dp, GlassStroke, PillShape)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            // Search leads; the temperature and time follow it at the same small size as the icons.
            // The items sit close together: each brings its own few dp, so the row adds none.
            RoundButton(Icons.Filled.Search, "Search", onSearch)
            if (weather != null) {
                Surface(
                    onClick = onWeather,
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
                    scale = TvFocus.scale(1.06f),
                    glow = TvFocus.glow(12.dp),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent,
                        contentColor = TextPrimary,
                        focusedContainerColor = FocusSurface,
                        focusedContentColor = OnFocusSurface,
                    ),
                ) {
                    // In the clock's face, so the two read as one quiet pair.
                    Text("${weather.temperature}°", style = StatusTimeStyle, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                }
            }
            // Small and on one line with the buttons: the time is there to glance at, not to compete
            // with the app on show. The large time and date are on the Ambient screen.
            if (showClock || keepClockSpace) {
                // When it comes and goes, only the text fades: its space stays, so the weather beside it
                // doesn't slide about under the viewer's focus.
                val clockAlpha by animateFloatAsState(if (showClock) 1f else 0f, tween(250), label = "clock")
                // 24-hour, with no AM / PM: four even-width digits (so it doesn't shuffle as it ticks).
                Text(
                    clock.time24,
                    style = StatusTimeStyle,
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp).graphicsLayer { alpha = clockAlpha },
                )
            }
            if (profile != null) {
                Surface(
                    onClick = onProfile,
                    modifier = Modifier.padding(horizontal = 3.dp).size(26.dp),
                    shape = ClickableSurfaceDefaults.shape(CircleShape),
                    scale = TvFocus.scale(1.1f),
                    glow = TvFocus.glow(14.dp),
                    border = pillButtonBorder(),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = ProfileColors[profile.color % ProfileColors.size],
                        contentColor = Color.White,
                        focusedContainerColor = ProfileColors[profile.color % ProfileColors.size],
                        focusedContentColor = Color.White,
                    ),
                ) {
                    Text(
                        profile.name.take(1).uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
            RoundButton(
                Icons.Filled.Settings,
                "Settings",
                onSettings,
                if (settingsFocus != null) Modifier.focusRequester(settingsFocus) else Modifier,
            )
        }
        GlanceRow(glances, Modifier.padding(top = 14.dp))
    }
}

/** The pill's outline and its faint glass: the wallpaper shows through. */
private val PillShape = RoundedCornerShape(50)
private val PillFill: Color get() = GlassFill.copy(alpha = (GlassFill.alpha * 1.8f).coerceAtMost(0.75f))

/** An icon inside the pill: no circle of its own until it's highlighted. */
@Composable
private fun RoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(30.dp).then(modifier),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = TvFocus.scale(1.1f),
        glow = TvFocus.glow(14.dp),
        border = pillButtonBorder(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = TextSecondary,
            focusedContainerColor = FocusSurface,
            focusedContentColor = OnFocusSurface,
        ),
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.align(Alignment.Center).size(18.dp))
    }
}

@Composable
private fun GlanceRow(glances: GlanceStrip, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        glances.nowPlaying?.let { NowPlayingChip(it, glances.onPlayPause) }
        if (glances.games.isNotEmpty()) RotatingChip(glances.games.take(6).map { it.line() }, maxWidth = 300)
        if (glances.headlines.isNotEmpty()) RotatingChip(glances.headlines, maxWidth = 420)
        glances.connection?.let { c ->
            GlanceChip(listOfNotNull(if (c.online || c.network == "Offline") c.network else "${c.network} · no internet", c.bluetooth).joinToString("  ·  "))
        }
    }
}

private fun Game.line(): String {
    val score = if (awayScore.isNotBlank() && homeScore.isNotBlank()) "$away $awayScore – $homeScore $home" else "$away @ $home"
    return "$score · $status"
}

@Composable
private fun GlanceChip(text: String, maxWidth: Int = 360) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(GlassPanel.copy(alpha = 0.72f))
            .border(1.dp, GlassStroke, RoundedCornerShape(50))
            .widthIn(max = maxWidth.dp)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Cycles through [lines] every few seconds with a cross-fade. */
@Composable
private fun RotatingChip(lines: List<String>, maxWidth: Int) {
    val index by produceState(0, lines) {
        while (true) {
            delay(7.seconds)
            value = (value + 1) % lines.size.coerceAtLeast(1)
        }
    }
    AnimatedContent(
        targetState = lines.getOrElse(index) { lines.first() },
        transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(300)) },
        label = "glance",
    ) { line -> GlanceChip(line, maxWidth) }
}

@Composable
private fun NowPlayingChip(playing: NowPlaying, onPlayPause: () -> Unit) {
    // The chip takes on the cover's colour, so it changes with each song.
    val cover = remember(playing.art) { playing.art?.let { averageColour(it) } }
    val fill by animateColorAsState(
        (cover?.let { lerp(GlassPanel, it, 0.55f) } ?: GlassPanel).copy(alpha = 0.78f),
        tween(600),
        label = "nowPlayingFill",
    )
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(fill)
            .border(1.dp, GlassStroke, RoundedCornerShape(50))
            .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val art = playing.art
        if (art != null) Image(art, null, Modifier.size(30.dp).clip(CircleShape))
        Column(Modifier.widthIn(max = 260.dp)) {
            Text(playing.title, style = MaterialTheme.typography.labelMedium, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            playing.artist?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Surface(
            onClick = onPlayPause,
            modifier = Modifier.size(32.dp),
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            scale = TvFocus.scale(1.12f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = GlassFill,
                contentColor = TextPrimary,
                focusedContainerColor = FocusSurface,
                focusedContentColor = OnFocusSurface,
            ),
        ) {
            if (playing.playing) {
                Text("❚❚", style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.Center))
            } else {
                Icon(Icons.Filled.PlayArrow, "Play", Modifier.align(Alignment.Center).size(20.dp))
            }
        }
    }
}

/** The current time and date as display text (e.g. "9:15" and "Saturday, November 14"). */
@Composable
internal fun rememberClock(): ClockText {
    val context = LocalContext.current
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            // Kept to the minute, so Home only redraws when the time shown changes (it has no
            // seconds). Checked every few seconds so a clock correction after boot shows quickly.
            val t = System.currentTimeMillis()
            value = t - t % 60_000
            delay((60_000 - t % 60_000).coerceAtMost(5_000).milliseconds)
        }
    }
    // Re-read on every tick (cheap) so a change to the system 12/24-hour setting shows within a minute.
    val is24h = DateFormat.is24HourFormat(context)
    val timeFormat = remember(is24h) { SimpleDateFormat(if (is24h) "H:mm" else "h:mm", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()) }
    val periodFormat = remember { SimpleDateFormat("a", Locale.getDefault()) }
    val time24Format = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val date = Date(now)
    return ClockText(
        time = timeFormat.format(date),
        date = dateFormat.format(date),
        period = if (is24h) null else periodFormat.format(date),
        hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY),
        time24 = time24Format.format(date),
    )
}

/** The time (and temperature) in the top bar: digits as tall as the Settings icon, all one width. */
private val StatusTimeStyle = androidx.compose.ui.text.TextStyle(
    fontFamily = com.example.velashelf.ui.theme.ClockFont,
    fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
    fontSize = 18.sp,
    lineHeight = 22.sp,
    letterSpacing = 0.3.sp,
    fontFeatureSettings = "tnum",
)

/**
 * [time] follows the TV's 12/24-hour setting; [time24] is always 24-hour ("21:07"), for the top
 * bar. [period] is AM / PM, or null on a 24-hour clock; [hour] is 0-23.
 */
internal data class ClockText(val time: String, val date: String, val period: String?, val hour: Int, val time24: String = time)

/** The cover's overall colour: the picture shrunk to a single pixel. */
private fun averageColour(art: ImageBitmap): Color? = runCatching {
    var bitmap = art.asAndroidBitmap()
    if (android.os.Build.VERSION.SDK_INT >= 26 && bitmap.config == android.graphics.Bitmap.Config.HARDWARE) {
        bitmap = bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
    }
    val pixel = android.graphics.Bitmap.createScaledBitmap(bitmap, 1, 1, true)
    Color(pixel.getPixel(0, 0)).copy(alpha = 1f)
}.getOrNull()

/** Inside the pill the buttons draw no ring of their own; only the highlighted one gets an outline. */
@Composable
private fun pillButtonBorder() = ClickableSurfaceDefaults.border(
    border = androidx.tv.material3.Border.None,
    focusedBorder = androidx.tv.material3.Border(focusStroke(), shape = CircleShape),
)
