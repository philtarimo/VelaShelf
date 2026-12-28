package com.example.velashelf.ui.home

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.data.WeatherNow
import com.example.velashelf.glance.NowPlaying
import com.example.velashelf.ui.components.ExtraIcons
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary

/** Soft shadow under shelf text, so it reads over any wallpaper or app colour. */
private val SpotlightShadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), blurRadius = 12f)

/** The app card's height in the spotlight: its own 16:9 card, kept at a size that stays sharp. */
private val SpotlightCardHeight = 164.dp

/**
 * App Spotlight: the top shelf for a favorite that has nothing of its own to show. Its name, what
 * kind of app it is, and an Open button, beside the app's own card at a size that stays sharp. The
 * app's colour already glows behind Home (the ambient light), so the shelf never looks empty.
 */
@Composable
internal fun AppSpotlight(
    app: LauncherApp,
    loadArtwork: suspend (LauncherApp) -> AppArtwork,
    recentlyOpened: Boolean,
    sidePadding: Dp,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val artwork by produceState<AppArtwork?>(null, app.id, app.version) { value = loadArtwork(app) }
    val kind = remember(app.packageName) {
        // Apps only say what kind they are from Android 8.
        if (android.os.Build.VERSION.SDK_INT < 26) null
        else runCatching { context.packageManager.getApplicationInfo(app.packageName, 0).category }.getOrNull()?.let(::categoryLabel)
    }
    val detail = listOfNotNull(kind, if (recentlyOpened) "Opened recently" else null).joinToString("  ·  ")

    Row(
        modifier.fillMaxSize().padding(start = sidePadding + 4.dp, end = sidePadding + 4.dp, bottom = 22.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f).padding(end = 32.dp, bottom = 4.dp)) {
            Text(
                app.label,
                style = MaterialTheme.typography.displaySmall.copy(shadow = SpotlightShadow),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail.isNotEmpty()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyLarge.copy(shadow = SpotlightShadow),
                    color = TextSecondary,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            GlassButton("Open", onOpen, icon = Icons.Filled.PlayArrow)
        }
        val shape = RoundedCornerShape(16.dp)
        Box(
            Modifier.height(SpotlightCardHeight).aspectRatio(16f / 9f).clip(shape)
                .background(artwork?.tint ?: Color.White.copy(alpha = 0.06f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), shape),
        ) {
            artwork?.card?.let { Image(it, contentDescription = app.label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        }
    }
}

/** The kind of app, as Android lists it; null when the app doesn't say. */
private fun categoryLabel(category: Int): String? = when (category) {
    ApplicationInfo.CATEGORY_VIDEO -> "Movies and TV"
    ApplicationInfo.CATEGORY_AUDIO -> "Music and audio"
    ApplicationInfo.CATEGORY_GAME -> "Games"
    ApplicationInfo.CATEGORY_IMAGE -> "Photos"
    ApplicationInfo.CATEGORY_NEWS -> "News"
    ApplicationInfo.CATEGORY_SOCIAL -> "Social"
    ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Tools"
    ApplicationInfo.CATEGORY_MAPS -> "Maps"
    else -> null
}

/**
 * The quiet view: the top shelf when there's nothing else to show (a folder, or no favorites yet).
 * A large clock and the day over the wallpaper, with the weather and whatever is playing.
 */
@Composable
internal fun QuietShelf(
    weather: WeatherNow?,
    nowPlaying: NowPlaying?,
    sidePadding: Dp,
    modifier: Modifier = Modifier,
) {
    val clock = rememberClock()
    Column(modifier.fillMaxSize().padding(start = sidePadding + 4.dp, end = sidePadding + 4.dp, bottom = 22.dp), verticalArrangement = Arrangement.Bottom) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                clock.time,
                style = MaterialTheme.typography.displaySmall.copy(fontSize = MaterialTheme.typography.displaySmall.fontSize * 1.5f, lineHeight = MaterialTheme.typography.displaySmall.lineHeight * 1.4f, shadow = SpotlightShadow),
                color = TextPrimary,
            )
            clock.period?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.titleLarge.copy(shadow = SpotlightShadow),
                    color = TextSecondary,
                    modifier = Modifier.padding(start = 8.dp, bottom = 14.dp),
                )
            }
        }
        Text(clock.date, style = MaterialTheme.typography.titleLarge.copy(shadow = SpotlightShadow), color = TextSecondary)
        val lines = listOfNotNull(
            weather?.let { w ->
                listOfNotNull("${w.temperature}°  ${w.summary}", w.high?.let { h -> w.low?.let { l -> "High $h° · Low $l°" } }).joinToString("   ")
            },
        )
        lines.forEach {
            Text(it, style = MaterialTheme.typography.bodyLarge.copy(shadow = SpotlightShadow), color = TextSecondary, modifier = Modifier.padding(top = 6.dp))
        }
        if (nowPlaying != null && nowPlaying.playing) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(ExtraIcons.Sound, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    listOfNotNull(nowPlaying.title, nowPlaying.artist).joinToString(" · "),
                    style = MaterialTheme.typography.bodyLarge.copy(shadow = SpotlightShadow),
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(0.6f),
                )
            }
        }
    }
}
