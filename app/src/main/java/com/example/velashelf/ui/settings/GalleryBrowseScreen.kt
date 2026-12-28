package com.example.velashelf.ui.settings

import com.example.velashelf.premium.LocalPremium
import com.example.velashelf.premium.Premium
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.LauncherViewModel
import com.example.velashelf.ambient.GalleryItem
import com.example.velashelf.ambient.GalleryLibrary
import com.example.velashelf.ambient.PhotoDrop
import com.example.velashelf.data.AmbientStyle
import com.example.velashelf.data.GallerySource
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.LocalLook
import com.example.velashelf.ui.components.TileShape
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.home.focusPulse
import com.example.velashelf.ui.home.tileBorder
import com.example.velashelf.ui.theme.Accent
import com.example.velashelf.ui.theme.FocusGlow
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.GlassFillFocused
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch

/**
 * Browse the Gallery: every collection's pictures before choosing it, a ★ on the ones you like
 * (which make up My Favourites), and your own photos among them as one more collection.
 *
 * With [photosOnly] it's My Photos instead: just your own photos, and where you add them, sent
 * from a phone or picked on this TV.
 */
@Composable
fun GalleryBrowseScreen(
    vm: LauncherViewModel,
    /** Opens the TV's file picker; false if this TV has none. */
    onAddFromTv: () -> Boolean,
    onPreview: () -> Unit,
    photosOnly: Boolean = false,
) {
    val prefs by vm.ambient.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // "Your Wallpaper" is the Home picture, not a set to browse.
    val tabs = remember { if (photosOnly) listOf(GallerySource.PHOTOS) else GallerySource.entries.filter { it != GallerySource.WALLPAPER } }
    var tab by remember { mutableStateOf(prefs.gallerySource.takeIf { it in tabs } ?: tabs.first()) }
    val changes by GalleryLibrary.changes.collectAsState()
    val own = GalleryLibrary.folderFor(context, tab) != null
    // Online collections are fetched once per visit to the tab; your own ones follow every change.
    val items by produceState<List<GalleryItem>?>(null, tab, if (own) changes else 0) {
        value = null
        value = GalleryLibrary.items(context, tab)
    }
    val favourites by produceState(emptySet<String>(), changes) { value = GalleryLibrary.favouriteKeys(context) }
    // Online works whose shape turns out tall once their preview is in: the screensaver won't hang
    // those in this collection, so Browse doesn't offer them either. (The Met gives no shape up front.)
    val tallOnline = remember(tab) { mutableStateListOf<String>() }
    var viewing by remember { mutableStateOf<GalleryItem?>(null) }
    // Closing a picture puts the highlight back on its card, not on the first tab.
    val cardFocus = remember { mutableMapOf<String, FocusRequester>() }
    var lastViewed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(viewing) {
        if (viewing == null) lastViewed?.let { cardFocus[it]?.requestFocusSafely() }
    }
    var phone by remember { mutableStateOf(false) }
    var noPicker by remember { mutableStateOf(false) }
    // After the phone dialog, the highlight goes back to the button that opened it.
    val phoneButton = remember { FocusRequester() }
    var phoneOpened by remember { mutableStateOf(false) }
    LaunchedEffect(phone) { if (!phone && phoneOpened) phoneButton.requestFocusSafely() }
    val firstTab = remember { FocusRequester() }
    LaunchedEffect(Unit) { (if (photosOnly) phoneButton else firstTab).requestFocusSafely() }
    val showing = prefs.style == AmbientStyle.GALLERY && prefs.gallerySource == tab

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(start = 64.dp, end = 64.dp, top = 40.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SettingsHeader(
                    if (photosOnly) "My Photos" else "Browse the Gallery",
                    if (photosOnly) {
                        when (val n = items?.size) {
                            null -> "Your own pictures, kept on this TV only"
                            0 -> "None yet · your own pictures, kept on this TV only"
                            1 -> "1 photo · kept on this TV only"
                            else -> "$n photos · kept on this TV only"
                        }
                    } else "Look through each collection, and star the pictures you love",
                    Modifier.weight(1f),
                )
                // Any collection can be browsed; using a Premium one needs Premium.
                val premium = LocalPremium.current
                GlassButton(
                    if (showing) "Showing These" else if (!premium.owned && Premium.needs(tab)) "Use These Pictures  ★" else "Use These Pictures",
                    onClick = {
                        if (!premium.owned && Premium.needs(tab)) premium.ask(tab.title)
                        else vm.setAmbient(prefs.copy(style = AmbientStyle.GALLERY, gallerySource = tab))
                    },
                    icon = Icons.Filled.Check,
                )
                Spacer(Modifier.width(12.dp))
                GlassButton("Start Screensaver", onClick = onPreview, icon = Icons.Filled.PlayArrow)
            }
            Spacer(Modifier.height(18.dp))
            if (!photosOnly) LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                items(tabs, key = { it.name }) { source ->
                    Chip(
                        source.title,
                        selected = source == tab,
                        onClick = { tab = source },
                        modifier = if (source == tabs.first()) Modifier.focusRequester(firstTab) else Modifier,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                    noPicker && photosOnly -> "This TV has no file picker. Send photos from your phone instead."
                    photosOnly -> "Send photos from your phone over your home Wi-Fi, or pick them on this TV. They're resized to suit the TV."
                    else -> tab.description
                },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f),
                )
                if (photosOnly) {
                    GlassButton(
                        "Send from Your Phone",
                        onClick = {
                            phoneOpened = true
                            phone = true
                        },
                        icon = Icons.Filled.Add,
                        modifier = Modifier.focusRequester(phoneButton),
                    )
                    Spacer(Modifier.width(12.dp))
                    GlassButton("Add from This TV", onClick = { noPicker = !onAddFromTv() }, icon = Icons.Filled.Add)
                }
            }
            Spacer(Modifier.height(16.dp))
            val list = items?.filter { it.key !in tallOnline }
            when {
                list == null -> Message("Finding pictures…")
                list.isEmpty() -> Message(
                    when (tab) {
                        GallerySource.FAVOURITES -> "No favorites yet. Open any picture in the other collections and choose Add to Favorites."
                        GallerySource.PHOTOS -> if (photosOnly) "No photos yet. Send some from your phone, or add them from this TV."
                        else "No photos yet. Add your own in Screensaver › My Photos."
                        else -> "Couldn't reach the collection. Check the TV's internet connection."
                    }
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(top = 10.dp, bottom = 48.dp, start = 4.dp, end = 4.dp),
                ) {
                    items(list, key = { it.key + (it.file?.name ?: "") }) { item ->
                        val id = item.key + (item.file?.name ?: "")
                        PictureCard(
                            item,
                            item.key in favourites,
                            Modifier.focusRequester(cardFocus.getOrPut(id) { FocusRequester() }),
                            onShape = { image -> if (item.work != null && image.width < image.height * 1.2f) tallOnline.add(item.key) },
                        ) {
                            lastViewed = id
                            viewing = item
                        }
                    }
                }
            }
        }

        viewing?.let { item ->
            PictureViewer(
                item = item,
                favourite = item.key in favourites,
                // From My Favourites, removing the favourite removes the picture from view.
                canDelete = tab == GallerySource.PHOTOS,
                onFavourite = { on ->
                    if (on) {
                        GalleryLibrary.addFavourite(context, item)
                    } else {
                        GalleryLibrary.removeFavourite(context, item.key)
                        // In My Favourites the picture itself is gone now, so it closes.
                        if (tab == GallerySource.FAVOURITES) viewing = null
                        true
                    }
                },
                onDelete = {
                    scope.launch { GalleryLibrary.delete(context, item) }
                    viewing = null
                },
                onClose = { viewing = null },
            )
        }
        if (phone) PhoneDialog(onClose = { phone = false })
    }
}

@Composable
private fun Message(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = TextSecondary, modifier = Modifier.padding(top = 40.dp))
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // In the page's colour, like the rest of Settings.
    val tint = com.example.velashelf.ui.components.LocalFocusTint.current ?: Accent
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        scale = TvFocus.scale(1.05f),
        glow = TvFocus.glow(14.dp, tint.copy(alpha = 0.45f)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) tint.copy(alpha = 0.35f) else GlassFill,
            focusedContainerColor = androidx.compose.ui.graphics.lerp(Color(0xFF1B1F2A), tint, 0.45f),
            contentColor = if (selected) TextPrimary else TextSecondary,
            focusedContentColor = Color.White,
        ),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
    }
}

@Composable
private fun PictureCard(
    item: GalleryItem,
    favourite: Boolean,
    modifier: Modifier = Modifier,
    /** Called with the preview once it's loaded, so its shape is known. */
    onShape: (ImageBitmap) -> Unit = {},
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val labelAlpha by animateFloatAsState(if (focused) 1f else 0f, label = "pictureLabel")
    val picture by produceState<ImageBitmap?>(null, item.key, item.file) {
        value = GalleryLibrary.picture(context, item, 480)?.also(onShape)
    }
    Column {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            modifier = modifier.fillMaxWidth().aspectRatio(16f / 9f),
            shape = ClickableSurfaceDefaults.shape(TileShape),
            scale = TvFocus.scale(LocalLook.current.focusZoom.scale),
            border = tileBorder(),
            glow = TvFocus.glow(22.dp, FocusGlow.copy(alpha = FocusGlow.alpha * (0.55f + 0.45f * focusPulse(focused)))),
            colors = ClickableSurfaceDefaults.colors(containerColor = GlassFill, focusedContainerColor = GlassFillFocused),
        ) {
            Box(Modifier.fillMaxSize()) {
                picture?.let { Image(it, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                if (favourite) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Star, contentDescription = "Favorite", tint = Color(0xFFFFD166), modifier = Modifier.size(18.dp)) }
                }
            }
        }
        Text(
            item.title ?: "",
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp).graphicsLayer { alpha = labelAlpha },
        )
    }
}

/** One picture full screen, as the screensaver would show it, with its ★ and (for photos) Delete. */
@Composable
private fun PictureViewer(
    item: GalleryItem,
    favourite: Boolean,
    canDelete: Boolean,
    onFavourite: suspend (Boolean) -> Boolean,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picture by produceState<ImageBitmap?>(null, item.key, item.file) {
        value = GalleryLibrary.picture(context, item, 480)
        value = GalleryLibrary.picture(context, item, 1920) ?: value
    }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusSafely() }

    // A full-screen dialog, so the highlight stays on its buttons and can't wander onto the grid behind.
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        picture?.let { image ->
            val tall = image.width < image.height * 1.2f
            if (tall) {
                Image(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(48.dp).graphicsLayer { alpha = 0.55f })
            }
            Image(image, item.title, contentScale = if (tall) ContentScale.Fit else ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f)))
                .padding(start = 64.dp, end = 64.dp, top = 60.dp, bottom = 40.dp),
        ) {
            item.title?.let { Text(it, style = MaterialTheme.typography.headlineSmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            item.credit?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.75f), maxLines = 1) }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassButton(
                    when {
                        saving -> "Saving…"
                        favourite -> "Remove from Favorites"
                        else -> "Add to Favorites"
                    },
                    onClick = {
                        if (saving) return@GlassButton
                        saving = true
                        failed = false
                        scope.launch {
                            failed = !onFavourite(!favourite)
                            saving = false
                        }
                    },
                    icon = Icons.Filled.Star,
                    modifier = Modifier.focusRequester(first),
                )
                if (canDelete) GlassButton("Delete Photo", onClick = onDelete, icon = Icons.Filled.Delete)
                GlassButton("Back", onClick = onClose)
                if (failed) Text("Couldn't save it: check the internet connection.", color = Color.White.copy(alpha = 0.8f))
            }
        }
    }
    }
}

/** The QR code and address for sending photos from a phone; the TV listens only while it's open. */
@Composable
private fun PhoneDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    // Started as it's created, so its address is known before the screen first reads it.
    val drop = remember { PhotoDrop(context.applicationContext).also { it.start() } }
    DisposableEffect(drop) { onDispose { drop.stop() } }
    val address = remember(drop) { drop.address }
    val received by drop.received.collectAsState()
    val qr = remember(address) { address?.let { qrCode(it, 560) } }
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { close.requestFocusSafely() }

    // A dialog, so the highlight stays on Done and can't wander onto the grid behind.
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
        Column(
            // Solid, so the grid behind doesn't show through the instructions.
            Modifier.width(860.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFF181B22)).padding(36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Send Photos from Your Phone", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
            Spacer(Modifier.height(18.dp))
            if (address == null || qr == null) {
                Text(
                    "The TV isn't on a home network, so a phone can't reach it. Connect it to Wi-Fi or Ethernet and try again.",
                    style = MaterialTheme.typography.bodyLarge, color = TextSecondary, textAlign = TextAlign.Center,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(qr, contentDescription = "QR code", modifier = Modifier.size(260.dp).clip(RoundedCornerShape(16.dp)))
                    Spacer(Modifier.width(32.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "1. Scan the code with your phone's camera.\n2. Choose your photos and they come straight here, over your Wi-Fi.",
                            style = MaterialTheme.typography.bodyLarge, color = TextPrimary,
                        )
                        Spacer(Modifier.height(14.dp))
                        Text("Or open in the phone's browser:", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Text(address, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            if (received == 0) "Waiting for photos… The phone must be on the same Wi-Fi as the TV."
                            else "$received photo${if (received == 1) "" else "s"} added to My Photos",
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (received == 0) TextSecondary else Accent,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            GlassButton("Done", onClick = onClose, modifier = Modifier.focusRequester(close))
        }
    }
    }
}

/** [text] as a black-on-white QR code, [size] pixels square. */
private fun qrCode(text: String, size: Int): ImageBitmap? = runCatching {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 2))
    val pixels = IntArray(size * size) { i -> if (matrix[i % size, i / size]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}.getOrNull()
