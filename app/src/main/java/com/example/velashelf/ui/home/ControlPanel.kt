package com.example.velashelf.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import com.example.velashelf.glance.NowPlaying
import com.example.velashelf.ui.theme.TextTertiary
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.control.SleepTimer
import com.example.velashelf.data.TvInput
import com.example.velashelf.glance.ConnectionSource
import com.example.velashelf.ui.components.ExtraIcons
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.SectionHeader
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.InkRaised
import com.example.velashelf.ui.theme.GlassStroke
import com.example.velashelf.ui.theme.TextPrimary
import kotlinx.coroutines.delay

/** TV pages the panel can open; they're the TV's own (picture modes and the like aren't open to apps). */
enum class SystemPage { WIFI, BLUETOOTH, PICTURE, SOUND, ALL }

/**
 * The control panel, from the gear on Home: a slim glass column at the right edge, over a dimmed
 * Home, like Apple TV's Control Center. Quick things first (sleep, screensaver, inputs), the TV's
 * own settings pages next, and Settings at the bottom. Back closes it.
 *
 * Kids viewers get only the sleep timer, the screensaver and inputs (which keep their bedtime and
 * daily limit): no network, Bluetooth or settings.
 */
@Composable
fun ControlPanel(
    restricted: Boolean,
    inputs: List<TvInput>,
    nowPlaying: NowPlaying?,
    appName: (String) -> String?,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onDismiss: () -> Unit,
    onScreensaver: () -> Unit,
    onInput: (TvInput) -> Unit,
    onSystemPage: (SystemPage) -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val endsAt by SleepTimer.endsAt.collectAsState()
    // What's left on the sleep timer, kept up to date while the panel is open.
    val now by produceState(System.currentTimeMillis(), endsAt) {
        while (true) {
            value = System.currentTimeMillis()
            delay(15_000)
        }
    }
    val connection = remember { runCatching { ConnectionSource.read(context) }.getOrNull() }
    val first = remember { FocusRequester() }
    val slide = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        first.requestFocusSafely()
        slide.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .graphicsLayer { translationX = slide.value * 80.dp.toPx(); alpha = 1f - slide.value }
                    .padding(24.dp)
                    .width(420.dp)
                    .fillMaxHeight()
                    // Nearly solid, so Home's status row doesn't show through under the heading.
                    .background(InkRaised.copy(alpha = 0.97f), RoundedCornerShape(28.dp))
                    .border(1.dp, GlassStroke, RoundedCornerShape(28.dp))
                    .padding(horizontal = 16.dp, vertical = 24.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "Control Center",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    modifier = Modifier.padding(start = 20.dp, bottom = 16.dp),
                )
                if (nowPlaying != null) {
                    val app = appName(nowPlaying.packageName)
                    GlassRow(
                        nowPlaying.title,
                        onClick = onPlayPause,
                        subtitle = listOfNotNull(nowPlaying.artist?.takeIf { it.isNotBlank() }, app).joinToString(" · ").ifEmpty { null },
                        leading = {
                            val art = nowPlaying.art
                            if (art != null) {
                                Image(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
                            } else {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(24.dp))
                            }
                        },
                        trailing = {
                            Text(
                                if (nowPlaying.playing) "Playing" else "Paused",
                                style = MaterialTheme.typography.labelMedium,
                                color = LocalContentColor.current.copy(alpha = 0.7f),
                            )
                        },
                        // Nothing sits beside the row, so Left and Right are free to skip.
                        modifier = Modifier.fillMaxWidth().focusRequester(first).onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionLeft -> { onPrevious(); true }
                                Key.DirectionRight -> { onNext(); true }
                                else -> false
                            }
                        },
                    )
                    Text(
                        "OK to play or pause · Left and Right to skip",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                        modifier = Modifier.padding(start = 20.dp, top = 2.dp, bottom = 12.dp),
                    )
                }
                GlassRow(
                    "Sleep Timer",
                    onClick = { SleepTimer.next(context) },
                    subtitle = if (endsAt == null) "Off · press OK to set" else SleepTimer.describe(now) + " · OK for more, or off",
                    icon = ExtraIcons.Moon,
                    modifier = Modifier.fillMaxWidth().then(if (nowPlaying == null) Modifier.focusRequester(first) else Modifier),
                )
                GlassRow(
                    "Screensaver",
                    onClick = {
                        onDismiss()
                        onScreensaver()
                    },
                    subtitle = "Start it now",
                    icon = ExtraIcons.Landscape,
                    modifier = Modifier.fillMaxWidth(),
                )

                val connected = inputs.filter { it.connected }.ifEmpty { inputs }.take(5)
                if (connected.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    SectionHeader("Inputs", Modifier.padding(start = 16.dp))
                    connected.forEach { input ->
                        GlassRow(
                            input.label,
                            onClick = {
                                onDismiss()
                                onInput(input)
                            },
                            icon = ExtraIcons.Input,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                if (!restricted) {
                    Spacer(Modifier.height(18.dp))
                    SectionHeader("TV", Modifier.padding(start = 16.dp))
                    GlassRow(
                        "Network",
                        onClick = { onSystemPage(SystemPage.WIFI) },
                        subtitle = connection?.let { if (it.online || it.network == "Offline") it.network else "${it.network} · no internet" },
                        icon = ExtraIcons.Wifi,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassRow(
                        "Bluetooth",
                        onClick = { onSystemPage(SystemPage.BLUETOOTH) },
                        subtitle = connection?.bluetooth ?: "Headphones, speakers and remotes",
                        icon = ExtraIcons.Bluetooth,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassRow("Picture", onClick = { onSystemPage(SystemPage.PICTURE) }, icon = ExtraIcons.Tv, modifier = Modifier.fillMaxWidth())
                    GlassRow(
                        "Sound",
                        onClick = { onSystemPage(SystemPage.SOUND) },
                        subtitle = "Audio output and sound mode",
                        icon = ExtraIcons.Sound,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Spacer(Modifier.height(18.dp))
                GlassRow(
                    "Settings",
                    onClick = {
                        onDismiss()
                        onSettings()
                    },
                    subtitle = if (restricted) null else "VelaShelf",
                    icon = Icons.Filled.Settings,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!restricted) {
                    GlassRow(
                        "TV Settings",
                        onClick = { onSystemPage(SystemPage.ALL) },
                        icon = ExtraIcons.Tv,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
