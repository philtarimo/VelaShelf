package com.example.velashelf.ui.search

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape

import com.example.velashelf.ui.components.ExtraIcons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberUpdatedState
import com.example.velashelf.phone.PhoneKeyboard
import com.example.velashelf.ui.components.PhoneLinkDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.data.Title
import com.example.velashelf.data.Titles
import com.example.velashelf.data.WatchItem
import com.example.velashelf.data.toMediaItem
import com.example.velashelf.livetv.Channel
import com.example.velashelf.livetv.LiveTvState
import com.example.velashelf.livetv.nowAndNext
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.components.TvTextField
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.home.AppTile
import com.example.velashelf.ui.home.MediaRow
import com.example.velashelf.ui.home.ShelfHeadline
import com.example.velashelf.ui.theme.FocusSurface
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.OnFocusSurface
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

private val Side = 56.dp

/**
 * One search for everything on the TV: a single line to type in (or speak into, where the TV has
 * voice input), and below it only the kinds of thing that matched, each as one row:
 *  - Apps on this viewer's Home;
 *  - Channels, by name, number or what's on now;
 *  - Series & Films, from TMDB, which open their own page (where to watch, Watchlist).
 * With nothing typed yet, it shows the viewer's Watchlist, or a single quiet line.
 */
@Composable
fun SearchScreen(
    apps: List<LauncherApp>,
    liveTv: LiveTvState,
    /** Series and films (TMDB) are searched; off for kids viewers and builds without TMDB. */
    titlesOn: Boolean,
    watchlist: List<WatchItem>,
    lockedApps: Set<String>,
    loadArtwork: suspend (LauncherApp) -> AppArtwork,
    onLaunch: (LauncherApp) -> Unit,
    onWatchChannel: (Channel) -> Unit,
    onOpenTitle: (Title) -> Unit,
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()

    val field = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { field.requestFocusSafely() }

    // Typing from a phone: its page is served only once asked for, until Search closes.
    var phone by remember { mutableStateOf<PhoneKeyboard?>(null) }
    var phoneDialog by remember { mutableStateOf(false) }
    val latestQuery by rememberUpdatedState(query)
    DisposableEffect(phone) {
        val running = phone
        onDispose { running?.stop() }
    }

    // Spoken searches, where the TV has a speech recogniser (Google TV does; many others don't).
    val speech = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Search")
    }
    val canSpeak = remember { runCatching { context.packageManager.queryIntentActivities(speech, 0).isNotEmpty() }.getOrDefault(false) }
    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { query = it }
        }
    }

    val appHits = remember(q, apps) {
        if (q.isEmpty()) emptyList() else apps.filter { it.label.contains(q, ignoreCase = true) }
            .sortedBy { if (it.label.startsWith(q, ignoreCase = true)) 0 else 1 }.take(12)
    }
    val now = System.currentTimeMillis() / 60_000L
    val channelHits = remember(q, liveTv, now) {
        if (q.isEmpty()) emptyList() else liveTv.channels.asSequence().mapNotNull { ch ->
            val on = liveTv.guide[ch.url]?.nowAndNext(now * 60_000L)?.first?.title
            when {
                ch.name.contains(q, ignoreCase = true) || ch.number.startsWith(q) -> ch to on
                on != null && on.contains(q, ignoreCase = true) -> ch to on
                else -> null
            }
        }.take(12).toList()
    }
    // Asked for once typing pauses, not on every letter.
    var titleHits by remember { mutableStateOf<List<Title>>(emptyList()) }
    var titlesFor by remember { mutableStateOf("") }
    LaunchedEffect(q, titlesOn) {
        if (!titlesOn || q.length < 2) {
            titleHits = emptyList()
            titlesFor = q
            return@LaunchedEffect
        }
        delay(450.milliseconds)
        titleHits = Titles.search(q).take(20)
        titlesFor = q
    }

    // Down from the search line goes to the first thing in the top row, not whatever card happens
    // to sit under the middle of the line.
    val firstResult = remember { FocusRequester() }
    val top = when {
        q.isEmpty() -> "watchlist".takeIf { watchlist.isNotEmpty() }
        appHits.isNotEmpty() -> "apps"
        channelHits.isNotEmpty() -> "channels"
        titleHits.isNotEmpty() -> "titles"
        else -> null
    }

    Column(Modifier.fillMaxSize().padding(top = 56.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Side + 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TvTextField(
                value = query,
                onValueChange = { query = it.take(64) },
                placeholder = if (titlesOn) "Apps, channels, series and films" else "Apps and channels",
                focusRequester = field,
                modifier = Modifier.weight(1f).focusProperties { if (top != null) down = firstResult }
                    // Right goes on to Speak and Phone; the on-screen keyboard has its own arrows for
                    // moving along the text.
                    .onPreviewKeyEvent { event ->
                        event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight && focusManager.moveFocus(FocusDirection.Right)
                    },
            )
            if (canSpeak) {
                Spacer(Modifier.width(16.dp))
                GlassButton("Speak", onClick = { runCatching { listen.launch(speech) } }, icon = ExtraIcons.Mic)
            }
            Spacer(Modifier.width(16.dp))
            GlassButton(
                "Phone",
                onClick = {
                    if (phone == null) phone = PhoneKeyboard(current = { latestQuery }).also { it.start() }
                    phoneDialog = true
                },
                icon = ExtraIcons.Phone,
            )
        }

        phone?.let { keyboard ->
            val typed by keyboard.text.collectAsState()
            val connected by keyboard.connected.collectAsState()
            // The first letters from the phone close the code, so the results show as they type.
            LaunchedEffect(typed) {
                typed?.let {
                    query = it
                    phoneDialog = false
                }
            }
            if (phoneDialog) {
                PhoneLinkDialog(
                    title = "Type from Your Phone",
                    steps = "1. Scan the code with your phone's camera.\n2. Type on the phone and it appears here as you go.",
                    address = keyboard.address,
                    status = if (connected) "Phone connected. Start typing." else "Waiting for your phone… It must be on the same Wi-Fi as the TV.",
                    done = connected,
                    onClose = { phoneDialog = false },
                )
            }
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 24.dp, bottom = 64.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (q.isEmpty()) {
                if (watchlist.isNotEmpty()) item("watchlist") {
                    Column {
                        ShelfHeadline("Your Watchlist", Side)
                        MediaRow(
                            watchlist.map { it.toMediaItem() }, rememberLazyListState(), Side, 24.dp,
                            { item -> watchlist.firstOrNull { it.title.key == item.id }?.let { onOpenTitle(it.title) } },
                            cardHeight = 150.dp, compact = true, firstFocus = firstResult,
                        )
                    }
                } else item("hint") {
                    Text(
                        if (titlesOn) "Find an app, a channel, or a series or film and where to watch it."
                        else "Find an app or a channel.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextTertiary,
                        modifier = Modifier.padding(horizontal = Side + 8.dp),
                    )
                }
                return@LazyColumn
            }
            if (appHits.isNotEmpty()) item("apps") {
                Column {
                    ShelfHeadline("Apps", Side)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = Side, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        itemsIndexed(appHits, key = { _, it -> it.id }) { i, app ->
                            val own = remember { FocusRequester() }
                            AppTile(
                                app = app,
                                loadArtwork = loadArtwork,
                                onClick = { onLaunch(app) },
                                onLongClick = {},
                                onFocused = {},
                                focusRequester = if (i == 0 && top == "apps") firstResult else own,
                                modifier = Modifier.width(240.dp),
                                locked = app.id in lockedApps,
                            )
                        }
                    }
                }
            }
            if (channelHits.isNotEmpty()) item("channels") {
                Column {
                    ShelfHeadline("Channels", Side)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = Side, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        itemsIndexed(channelHits, key = { _, it -> it.first.url }) { i, (channel, on) ->
                            ChannelCard(channel, on, if (i == 0 && top == "channels") Modifier.focusRequester(firstResult) else Modifier) { onWatchChannel(channel) }
                        }
                    }
                }
            }
            if (titleHits.isNotEmpty()) item("titles") {
                Column {
                    ShelfHeadline("Series & Films", Side)
                    MediaRow(
                        titleHits.map { it.toMediaItem() }, rememberLazyListState(), Side, 24.dp,
                        { item -> titleHits.firstOrNull { it.key == item.id }?.let(onOpenTitle) },
                        cardHeight = 150.dp, compact = true,
                        firstFocus = firstResult.takeIf { top == "titles" },
                    )
                }
            }
            // Only once every kind has had its say, so it doesn't flash up while titles are coming.
            if (appHits.isEmpty() && channelHits.isEmpty() && titleHits.isEmpty() && titlesFor == q) item("none") {
                Text(
                    "Nothing found for “$q”.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextTertiary,
                    modifier = Modifier.padding(horizontal = Side + 8.dp),
                )
            }
        }
    }
}

/** "4.1  WRAL" with what's on now under it. */
@Composable
private fun ChannelCard(channel: Channel, on: String?, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.width(300.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(16.dp)),
        scale = TvFocus.scale(1.05f),
        glow = TvFocus.glow(14.dp),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = GlassFill,
            contentColor = TextPrimary,
            focusedContainerColor = FocusSurface,
            focusedContentColor = OnFocusSurface,
        ),
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text(
                listOf(channel.number, channel.name).filter { it.isNotBlank() }.joinToString("  "),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                on?.let { "Now: $it" } ?: "Live",
                style = MaterialTheme.typography.bodyMedium,
                color = androidx.tv.material3.LocalContentColor.current.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
