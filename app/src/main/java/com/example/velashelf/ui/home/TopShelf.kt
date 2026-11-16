package com.example.velashelf.ui.home

import android.graphics.Bitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.player.PlaybackStatus
import com.example.velashelf.player.VlcVideo
import com.example.velashelf.ui.components.WallpaperFade
import com.example.velashelf.ui.theme.ClockFont
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.GlassStroke
import com.example.velashelf.ui.theme.LiveRed
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary
import kotlinx.coroutines.delay

data class PreviewChannel(val number: String, val name: String, val url: String)

/**
 * Top 45% hero. Live TV focused → muted libVLC preview of the last-watched channel.
 * Any other app → widescreen banner hero with a launch prompt.
 */
@Composable
fun TopShelf(
    app: LauncherApp?,
    height: Dp,
    previewChannel: PreviewChannel?,
    liveTvOpened: Boolean,
    loadArtwork: suspend (LauncherApp) -> AppArtwork,
    statusBar: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    // Clipped: the blurred, enlarged hero art must not spill onto the Favorites row below.
    Box(modifier.fillMaxWidth().height(height).clipToBounds()) {
        Crossfade(targetState = app, animationSpec = tween(450), label = "topShelf") { target ->
            when {
                target == null -> Box(Modifier.fillMaxSize())
                // Live TV was opened before and still has nothing to play: stop prompting.
                target.isLiveTv && previewChannel == null && liveTvOpened -> IdleHero()
                target.isLiveTv -> LiveTvHero(previewChannel)
                else -> AppHero(target, loadArtwork)
            }
        }
        statusBar()
    }
}

@Composable
private fun LiveTvHero(channel: PreviewChannel?) {
    // Debounce so flicking across the dock doesn't tune the HDHomeRun on every pass.
    var playUrl by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf(PlaybackStatus.Idle) }
    LaunchedEffect(channel?.url) {
        delay(450)
        playUrl = channel?.url
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (channel != null) {
            VlcVideo(
                url = playUrl,
                muted = true,
                fillScreen = true,
                useTextureView = true,
                onStatus = { status = it },
                modifier = Modifier.fillMaxSize(),
            )
        }
        HeroScrims()
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = 64.dp, bottom = 40.dp, end = 64.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(LiveRed))
                Spacer(Modifier.width(8.dp))
                Text("LIVE TV", style = MaterialTheme.typography.labelLarge, color = LiveRed)
            }
            Spacer(Modifier.height(8.dp))
            if (channel != null) {
                Text(
                    listOf(channel.number, channel.name).filter { it.isNotBlank() }.joinToString("  "),
                    style = MaterialTheme.typography.displaySmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val statusText = when (status) {
                    PlaybackStatus.Buffering -> "Tuning…"
                    PlaybackStatus.Error -> "Signal unavailable"
                    else -> null
                }
                if (statusText != null) {
                    Text(statusText, style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
                }
                Spacer(Modifier.height(16.dp))
                PromptPill("OK", "Watch Full Screen")
            } else {
                Text("Set up Live TV", style = MaterialTheme.typography.displaySmall, color = TextPrimary)
                Text(
                    "Connect an HDHomeRun tuner or add your own streams.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(16.dp))
                PromptPill("OK", "Open Live TV")
            }
        }
    }
}

/** Calm hero for Live TV with no channels: a large clock over the wallpaper, no setup prompt. */
@Composable
private fun IdleHero() {
    val clock = rememberClock()
    // Soft shadow keeps the thin numerals readable over a bright photo wallpaper.
    val shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 2f), blurRadius = 16f)
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = 64.dp, bottom = 32.dp, end = 64.dp),
        ) {
            Row {
                Text(
                    clock.time,
                    style = TextStyle(
                        fontFamily = ClockFont,
                        fontSize = 100.sp,
                        lineHeight = 108.sp,
                        fontWeight = FontWeight.ExtraLight,
                        letterSpacing = (-1).sp,
                        shadow = shadow,
                    ),
                    color = TextPrimary,
                    modifier = Modifier.alignByBaseline(),
                )
                if (clock.period != null) {
                    Text(
                        clock.period,
                        style = TextStyle(
                            fontFamily = ClockFont,
                            fontWeight = FontWeight.Light,
                            fontSize = 26.sp,
                            shadow = shadow,
                        ),
                        color = TextSecondary,
                        modifier = Modifier.padding(start = 12.dp).alignByBaseline(),
                    )
                }
            }
            Text(
                clock.date.uppercase(),
                style = TextStyle(
                    fontFamily = ClockFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 21.sp,
                    letterSpacing = 4.sp,
                    shadow = shadow,
                ),
                color = TextSecondary,
            )
        }
    }
}

@Composable
private fun AppHero(app: LauncherApp, loadArtwork: suspend (LauncherApp) -> AppArtwork) {
    val artwork by produceState<AppArtwork?>(null, app.id, app.version) { value = loadArtwork(app) }
    val art = artwork?.card
    // A real blur filter is costly on TV-stick GPUs and re-runs on every frame of the crossfade.
    // Shrinking the card to a few pixels and stretching it back gives the same soft glow for free.
    val glow = remember(art) {
        art?.let { Bitmap.createScaledBitmap(it.asAndroidBitmap(), 16, 9, true).asImageBitmap() }
    }

    Box(Modifier.fillMaxSize()) {
        if (glow != null) {
            Image(
                bitmap = glow,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.5f },
            )
        }
        HeroScrims()
        Row(
            Modifier
                .fillMaxSize()
                .padding(start = 64.dp, end = 64.dp, top = 96.dp, bottom = 40.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(48.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    app.label,
                    style = MaterialTheme.typography.displaySmall,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (app.isLeanback) "Android TV app" else "Mobile app",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(16.dp))
                PromptPill("OK", "Launch")
            }
            Box(
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(16f / 9f, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(20.dp))
                    .background(GlassFill)
                    .border(1.dp, GlassStroke, RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (art != null) {
                    Image(art, app.label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun HeroScrims() {
    Box(
        Modifier.fillMaxSize().background(
            Brush.horizontalGradient(
                0f to Color.Black.copy(alpha = 0.85f),
                0.55f to Color.Black.copy(alpha = 0.25f),
                1f to Color.Transparent,
            )
        )
    )
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.35f),
                0.25f to Color.Transparent,
                1f to Color.Transparent,
            )
        )
    )
    // Melt the hero's bottom edge into whichever wallpaper is set.
    WallpaperFade()
}

@Composable
private fun PromptPill(key: String, action: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Press", style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                .border(1.dp, GlassStroke, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 2.dp),
        ) {
            Text(key, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        }
        Spacer(Modifier.width(10.dp))
        Text("to $action", style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
    }
}
