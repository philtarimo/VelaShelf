package com.example.velashelf.ambient

import com.example.velashelf.data.DimLevel
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.animateFloatAsState
import com.example.velashelf.data.ScreensaverBrightness
import com.example.velashelf.data.DaySegment
import com.example.velashelf.ui.components.FlowWallpaper
import android.os.Bundle
import android.service.dreams.DreamService
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.example.velashelf.glance.NowPlaying
import com.example.velashelf.glance.NowPlayingSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.example.velashelf.data.AmbientPrefs
import com.example.velashelf.data.AmbientStyle
import com.example.velashelf.data.AppearancePrefs
import com.example.velashelf.data.SettingsStore
import com.example.velashelf.data.Wallpaper
import com.example.velashelf.data.WallpaperStore
import com.example.velashelf.data.WeatherNow
import com.example.velashelf.data.WeatherPrefs
import com.example.velashelf.data.WeatherSource
import com.example.velashelf.ui.components.ComposeOwner
import com.example.velashelf.ui.components.VideoWallpaper
import com.example.velashelf.ui.components.WallpaperPaint
import com.example.velashelf.ui.components.drawWallpaper
import com.example.velashelf.ui.home.rememberClock
import com.example.velashelf.ui.theme.ClockFont
import com.example.velashelf.ui.theme.VelaShelfTheme
import kotlinx.coroutines.delay
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes

/**
 * Ambient: the wallpaper drifting slowly with a large clock and the weather. The clock block moves
 * to a new spot every minute so nothing stays burnt into an OLED panel.
 */
@Composable
fun AmbientScene() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val look by store.appearance.collectAsState(AppearancePrefs())
    val prefs by store.ambient.collectAsState(AmbientPrefs())

    // Screensaver brightness. Only this window is dimmed, and only while it shows: the TV's own
    // brightness setting is never changed, so it's exactly as it was the moment the screensaver ends.
    val night by produceState(DaySegment.now() == DaySegment.NIGHT) {
        while (true) {
            delay(1.minutes)
            value = DaySegment.now() == DaySegment.NIGHT
        }
    }
    // The saved choice itself, null until it has loaded: the defaults above would otherwise dim the
    // first moment at night for someone who chose Normal.
    val saved by remember(store) { store.ambient.map { it.brightness to it.dimLevel } }.collectAsState(null)
    val level = saved?.second ?: DimLevel.MEDIUM
    val dim = when (saved?.first) {
        null, ScreensaverBrightness.NORMAL -> false
        ScreensaverBrightness.DIM -> true
        ScreensaverBrightness.NIGHT -> night
    }
    val window = (context as? android.app.Activity)?.window ?: (context as? android.service.dreams.DreamService)?.window
    LaunchedEffect(dim, level, window) {
        window?.let { w ->
            w.attributes = w.attributes.apply {
                screenBrightness = if (dim) level.brightness else android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }
    val weatherPrefs by store.weather.collectAsState(WeatherPrefs())
    val image by produceState<ImageBitmap?>(null, look.wallpaper, look.photoStamp) {
        value = if (look.wallpaper.hasImage) WallpaperStore(context).load(look.wallpaper, 0)?.asImageBitmap() else null
    }
    val weather by produceState<WeatherNow?>(null, weatherPrefs, prefs.showWeather) {
        value = null
        if (!prefs.showWeather || weatherPrefs.place == null) return@produceState
        while (true) {
            value = WeatherSource.current(weatherPrefs) ?: value
            delay(30.minutes)
        }
    }
    val song = rememberSong(prefs.showNowPlaying)
    if (prefs.style == AmbientStyle.GALLERY) {
        Box(Modifier.fillMaxSize()) {
            GalleryScene(prefs, image) { modifier, ink -> GalleryCorner(prefs.showClock, weather, song, modifier, ink) }
            DimLayer(if (dim) level.shade else 0f)
        }
        return
    }

    // Slow zoom and pan, like a camera drifting over the picture.
    val drift by rememberInfiniteTransition(label = "drift").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(90_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "drift",
    )
    val spot by produceState(0) {
        while (true) {
            delay(1.minutes)
            value = Random.nextInt(4)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val paint = WallpaperPaint(look.wallpaper.colors, image, dim = 0.25f)
        val video = look.videoUri
        if (look.wallpaper == Wallpaper.VIDEO && video != null) {
            VideoWallpaper(video, Modifier.fillMaxSize())
        } else {
            Canvas(
                Modifier.fillMaxSize().graphicsLayer {
                    val scale = 1.04f + 0.08f * drift
                    scaleX = scale
                    scaleY = scale
                    translationX = (drift - 0.5f) * size.width * 0.04f
                },
            ) { drawWallpaper(paint, size) }
            if (look.wallpaper == Wallpaper.FLOW) FlowWallpaper(Modifier.fillMaxSize())
        }
        if (prefs.showClock || weather != null || song != null) {
            Box(Modifier.fillMaxSize().padding(72.dp)) {
                val alignment = when (spot) {
                    0 -> Alignment.BottomStart
                    1 -> Alignment.TopStart
                    2 -> Alignment.BottomEnd
                    else -> Alignment.TopEnd
                }
                AnimatedContent(
                    targetState = alignment,
                    transitionSpec = { fadeIn(tween(1500)) togetherWith fadeOut(tween(1500)) },
                    modifier = Modifier.fillMaxSize(),
                    label = "spot",
                ) { target ->
                    Box(Modifier.fillMaxSize(), contentAlignment = target) {
                        ClockBlock(prefs.showClock, weather, song, target)
                    }
                }
            }
        }
        DimLayer(if (dim) level.shade else 0f)
    }
}

/**
 * A soft dark layer over the screensaver while it's dimmed: many TVs ignore an app's brightness
 * request (the backlight is the TV's own), and this works on every one. It fades in and out.
 */
@Composable
private fun DimLayer(shade: Float) {
    val alpha by animateFloatAsState(shade, tween(3000), label = "dim")
    if (alpha > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = alpha)))
}

/**
 * What's playing (Spotify, a podcast…), while it plays; null when [on] is off, nothing plays, or
 * VelaShelf has no media access. Follows the TV's media sessions only while the screensaver shows.
 */
@Composable
private fun rememberSong(on: Boolean): NowPlaying? {
    if (!on) return null
    val context = LocalContext.current
    // Shown at 56 dp, about 112 px on most TVs (up to 168 on 4K-density ones): kept sharper than
    // Home's small thumbnail.
    val source = remember { NowPlayingSource(context.applicationContext, artWidth = 192) }
    androidx.compose.runtime.DisposableEffect(source) {
        source.start()
        onDispose { source.stop() }
    }
    val now by source.state.collectAsState()
    return now?.takeIf { it.playing }
}

/** The song line: "♪ Title · Artist". */
private fun NowPlaying.line(): String = "♪  $title" + (artist?.takeIf { it.isNotBlank() }?.let { "  ·  $it" } ?: "")

/** Gallery's quiet corner: a small time and the weather, so the picture keeps the stage. */
@Composable
private fun GalleryCorner(showClock: Boolean, weather: WeatherNow?, song: NowPlaying?, modifier: Modifier, ink: Color) {
    if (!showClock && weather == null && song == null) return
    val clock = rememberClock()
    // Light text gets a soft shadow so it reads over a picture that fills the screen.
    val shadow = if (ink == Color.White) Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), blurRadius = 12f) else null
    Column(modifier) {
        if (showClock) {
            Text(
                clock.time + (clock.period?.let { " $it" } ?: ""),
                style = TextStyle(fontFamily = ClockFont, fontWeight = FontWeight.Light, fontSize = 32.sp, shadow = shadow),
                color = ink.copy(alpha = 0.85f),
            )
        }
        if (weather != null) {
            Text(
                "${weather.temperature}°  ${weather.summary}",
                style = TextStyle(fontFamily = ClockFont, fontSize = 17.sp, shadow = shadow),
                color = ink.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (song != null) {
            Text(
                song.line(),
                style = TextStyle(fontFamily = ClockFont, fontSize = 17.sp, shadow = shadow),
                color = ink.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 420.dp),
            )
        }
    }
}

@Composable
private fun ClockBlock(showClock: Boolean, weather: WeatherNow?, song: NowPlaying?, alignment: Alignment) {
    val clock = rememberClock()
    val shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 2f), blurRadius = 18f)
    val end = alignment == Alignment.BottomEnd || alignment == Alignment.TopEnd
    Column(horizontalAlignment = if (end) Alignment.End else Alignment.Start, modifier = Modifier.widthIn(max = 720.dp)) {
        if (showClock) {
            Text(
                clock.time + (clock.period?.let { " $it" } ?: ""),
                style = TextStyle(fontFamily = ClockFont, fontWeight = FontWeight.ExtraLight, fontSize = 120.sp, shadow = shadow),
                color = Color.White,
            )
            Text(
                clock.date.uppercase(),
                style = TextStyle(fontFamily = ClockFont, fontSize = 22.sp, letterSpacing = 4.sp, shadow = shadow),
                color = Color.White.copy(alpha = 0.8f),
            )
        }
        if (weather != null) {
            Text(
                "${weather.temperature}°  ${weather.summary}  ·  ${weather.place}",
                style = TextStyle(fontFamily = ClockFont, fontSize = 24.sp, shadow = shadow),
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.offset(y = 8.dp),
            )
        }
        if (song != null) {
            // Moves with the clock every minute, so the artwork never stays in one spot.
            androidx.compose.foundation.layout.Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 18.dp),
            ) {
                song.art?.let {
                    androidx.compose.foundation.Image(
                        it,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)),
                    )
                    androidx.compose.foundation.layout.Spacer(Modifier.size(14.dp))
                }
                Column {
                    Text(
                        "♪  ${song.title}",
                        style = TextStyle(fontFamily = ClockFont, fontSize = 24.sp, shadow = shadow),
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    song.artist?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            style = TextStyle(fontFamily = ClockFont, fontSize = 18.sp, shadow = shadow),
                            color = Color.White.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** The system screensaver (pick "VelaShelf Ambient" in the TV's screensaver settings). */
class AmbientDream : DreamService() {
    private var owner: ComposeOwner? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        val view = ComposeView(this)
        owner = ComposeOwner().also { it.attachTo(view) }
        view.setContent { VelaShelfTheme { AmbientScene() } }
        setContentView(view)
    }

    override fun onDetachedFromWindow() {
        owner?.destroy()
        owner = null
        super.onDetachedFromWindow()
    }
}

/** Ambient on demand (from a remote shortcut). Any button closes it. */
class AmbientActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { VelaShelfTheme { AmbientScene() } }
    }

    // Nothing on screen takes focus, so every button arrives here.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = true

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        finish()
        return true
    }
}
