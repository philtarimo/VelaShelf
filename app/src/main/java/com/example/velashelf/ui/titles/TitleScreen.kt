package com.example.velashelf.ui.titles

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.R
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.data.Title
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.RemoteImages
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.Scrim
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary

/**
 * One series or film, the way Apple TV shows a title: its picture across the screen, the name, a
 * line about it and a few words, then what you can do. Nothing else: no rows of "more like this".
 *
 *  - "Open in Netflix" for each app on this TV that streams it here (from JustWatch, via TMDB);
 *  - "Add to Watchlist", which keeps it on this viewer's list (and in the top shelf of the apps
 *    that carry it).
 */
@Composable
fun TitleScreen(
    title: Title,
    saved: Boolean,
    findApps: suspend (Title) -> List<LauncherApp>?,
    onOpen: (LauncherApp) -> Unit,
    onToggleSaved: (Set<String>) -> Unit,
) {
    val context = LocalContext.current
    val picture by produceState<ImageBitmap?>(null, title.image) {
        // A little larger than a card's, as it fills the screen; one at a time, so it's affordable.
        value = title.image?.let { RemoteImages.load(context, it.replace("/w500/", "/w780/"), maxWidth = 1280) }
    }
    val pictureAlpha by animateFloatAsState(if (picture != null) 1f else 0f, tween(500), label = "titlePicture")

    // null while it's being looked up; empty when none of this viewer's apps has it.
    var looked by remember(title.key) { mutableStateOf(false) }
    val apps by produceState<List<LauncherApp>?>(null, title.key) {
        value = findApps(title)
        looked = true
    }

    val first = remember { FocusRequester() }
    val saveButton = remember { FocusRequester() }
    // The first thing to press: the first app once known, the watchlist button until then.
    LaunchedEffect(looked) {
        if (!looked) saveButton.requestFocusSafely() else if (!apps.isNullOrEmpty()) first.requestFocusSafely()
    }

    Box(Modifier.fillMaxSize()) {
        picture?.let {
            Image(
                it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = pictureAlpha },
            )
        }
        // Darkens the left and the bottom, where the words are, and leaves the picture clear.
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(0f to Scrim.copy(alpha = 0.92f), 0.45f to Scrim.copy(alpha = 0.55f), 0.8f to Scrim.copy(alpha = 0f))
            )
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Scrim.copy(alpha = 0f), 1f to Scrim.copy(alpha = 0.75f))))

        Column(
            Modifier.align(Alignment.BottomStart).padding(start = 80.dp, end = 80.dp, bottom = 72.dp).widthIn(max = 760.dp),
        ) {
            Text(title.name, style = MaterialTheme.typography.displaySmall, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Text(title.meta, style = MaterialTheme.typography.titleMedium, color = TextSecondary)
            title.overview?.let {
                Spacer(Modifier.height(16.dp))
                Text(it, style = MaterialTheme.typography.bodyLarge, color = TextSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                apps.orEmpty().take(3).forEachIndexed { i, app ->
                    GlassButton(
                        "Open in ${app.label}",
                        onClick = { onOpen(app) },
                        icon = Icons.Filled.PlayArrow,
                        modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                    )
                }
                GlassButton(
                    if (saved) "On Watchlist" else "Watchlist",
                    onClick = { onToggleSaved(apps.orEmpty().map { it.packageName }.toSet()) },
                    icon = if (saved) Icons.Filled.Check else Icons.Filled.Add,
                    modifier = Modifier.focusRequester(saveButton),
                )
            }
            Spacer(Modifier.height(16.dp))
            val note = when {
                !looked -> "Finding where to watch…"
                apps == null -> "Couldn't find where to watch right now."
                apps!!.isEmpty() -> "Not on any of your apps."
                else -> null
            }
            if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = TextTertiary)
        }

        // The credits TMDB's and JustWatch's terms ask for, quietly in the corner.
        Row(
            Modifier.align(Alignment.BottomEnd).padding(end = 56.dp, bottom = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Where to watch: JustWatch", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
            Spacer(Modifier.width(10.dp))
            Image(painterResource(R.drawable.tmdb_logo), contentDescription = "TMDB", modifier = Modifier.height(10.dp))
        }
    }
}
