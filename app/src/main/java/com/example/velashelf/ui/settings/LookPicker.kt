package com.example.velashelf.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.data.AppearancePrefs
import com.example.velashelf.data.AppsLayout
import com.example.velashelf.data.HomeClock
import com.example.velashelf.data.LookPreset
import com.example.velashelf.data.ThemeMode
import com.example.velashelf.data.TileStyle
import com.example.velashelf.data.Wallpaper
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.GlassDialog
import com.example.velashelf.ui.components.LocalLook
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.components.TileShape
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.home.focusPulse
import com.example.velashelf.ui.home.tileBorder
import com.example.velashelf.ui.theme.Accent
import com.example.velashelf.ui.theme.FocusGlow
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.GlassFillFocused
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary

/**
 * The ready-made looks as a row of small previews of Home, each drawn from the settings it would
 * apply. The one [current] still matches carries a tick. [firstFocus], when given, goes on the
 * matching card (or the first), for screens that start on the picker.
 */
@Composable
fun LookPicker(
    current: AppearancePrefs,
    /** Saves the look: called with the change to make to the viewer's Appearance settings. */
    onApply: ((AppearancePrefs) -> AppearancePrefs) -> Unit,
    modifier: Modifier = Modifier,
    firstFocus: FocusRequester? = null,
    /** Width of each preview; narrower in Setup, where the page also holds a heading and buttons. */
    cardWidth: androidx.compose.ui.unit.Dp = 236.dp,
) {
    val focusIndex = LookPreset.entries.indexOfFirst { it.matches(current) }.coerceAtLeast(0)
    // A look picked while Home shows the viewer's own photo or video, waiting for an answer: getting
    // that wallpaper back would mean finding the file again, so it's never replaced without asking.
    var askFor by remember { mutableStateOf<LookPreset?>(null) }
    val ownWallpaper = current.wallpaper == Wallpaper.PHOTO || current.wallpaper == Wallpaper.VIDEO
    // A plain scrolling Row, not a lazy one: with only five cards, all of them exist from the start,
    // so [firstFocus] can land on the look in use even when it starts off screen. The padding
    // leaves room for a focused card's zoom and glow, which the scrolling row would cut off.
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        LookPreset.entries.forEachIndexed { index, preset ->
            LookCard(
                preset,
                chosen = preset.matches(current),
                width = cardWidth,
                onClick = { if (ownWallpaper) askFor = preset else onApply { preset.applyTo(it) } },
                modifier = if (firstFocus != null && index == focusIndex) Modifier.focusRequester(firstFocus) else Modifier,
            )
        }
    }
    askFor?.let { preset ->
        val mine = if (current.wallpaper == Wallpaper.VIDEO) "video" else "photo"
        GlassDialog(
            "Keep your $mine?",
            { askFor = null },
            "${preset.title} comes with its own wallpaper. Keep your $mine behind it, or use the look's? " +
                "To get your $mine back later, you'd choose it again from the device.",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val keep = remember { FocusRequester() }
                LaunchedEffect(Unit) { keep.requestFocusSafely() }
                GlassButton(
                    "Keep My ${mine.replaceFirstChar { it.uppercase() }}",
                    onClick = {
                        askFor = null
                        onApply { preset.applyTo(it, keepWallpaper = true) }
                    },
                    modifier = Modifier.focusRequester(keep),
                )
                GlassButton(
                    "Use the Look's Wallpaper",
                    onClick = {
                        askFor = null
                        onApply { preset.applyTo(it) }
                    },
                )
            }
        }
    }
}

@Composable
private fun LookCard(preset: LookPreset, chosen: Boolean, width: androidx.compose.ui.unit.Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(Modifier.width(width)) {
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
                Canvas(Modifier.fillMaxSize()) { drawLook(preset) }
                if (chosen) {
                    Box(
                        Modifier.align(Alignment.TopStart).padding(8.dp).size(26.dp).clip(CircleShape).background(Accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = "In use", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        Text(
            preset.title,
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
            modifier = Modifier.padding(top = 10.dp),
        )
        Text(
            preset.description,
            style = MaterialTheme.typography.bodySmall,
            color = if (focused) TextPrimary else TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.height(36.dp),
        )
    }
}

/** A tiny Home drawn from [preset]: its wallpaper, the top bar, and its rows of boxes. */
private fun DrawScope.drawLook(preset: LookPreset) {
    val w = size.width
    val h = size.height
    val light = preset.themeMode == ThemeMode.DAYLIGHT

    // The wallpaper.
    when (preset.wallpaper) {
        Wallpaper.DAILY -> {
            // A photo: sky, far hills and near hills.
            drawRect(Brush.verticalGradient(listOf(Color(0xFF6E9CC4), Color(0xFFE3B98A), Color(0xFFC98E5C))))
            val far = Path().apply {
                moveTo(0f, h * 0.58f); cubicTo(w * 0.2f, h * 0.42f, w * 0.35f, h * 0.5f, w * 0.5f, h * 0.44f)
                cubicTo(w * 0.7f, h * 0.36f, w * 0.85f, h * 0.5f, w, h * 0.46f); lineTo(w, h); lineTo(0f, h); close()
            }
            drawPath(far, Color(0xFF59677A))
            val near = Path().apply {
                moveTo(0f, h * 0.72f); cubicTo(w * 0.3f, h * 0.6f, w * 0.6f, h * 0.78f, w, h * 0.64f); lineTo(w, h); lineTo(0f, h); close()
            }
            drawPath(near, Color(0xFF2E3B2C))
        }
        Wallpaper.FLOW -> {
            drawRect(Brush.verticalGradient(preset.wallpaper.colors))
            listOf(
                Triple(Offset(w * 0.22f, h * 0.3f), Color(0xFF7B4DFF), 0.55f),
                Triple(Offset(w * 0.75f, h * 0.25f), Color(0xFF00B4D8), 0.5f),
                Triple(Offset(w * 0.55f, h * 0.8f), Color(0xFFFF5E8A), 0.45f),
            ).forEach { (c, color, r) ->
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f), Color.Transparent), c, w * r), w * r, c)
            }
        }
        else -> drawRect(Brush.verticalGradient(preset.wallpaper.colors))
    }
    // Dim (darker at night, lighter in Daylight), as Home applies it.
    drawRect(if (light) Color.White.copy(alpha = preset.dim / 100f * 0.55f) else Color.Black.copy(alpha = preset.dim / 100f * 0.6f))

    val ink = if (light) Color(0xFF1D1B22) else Color.White
    // Top bar: weather, time, search and viewer as small marks in the corner.
    repeat(3) { i -> drawCircle(ink.copy(alpha = 0.7f), radius = h * 0.025f, center = Offset(w * (0.82f + i * 0.05f), h * 0.08f)) }
    if (preset.homeClock == HomeClock.HEADING) {
        drawRoundRect(ink.copy(alpha = 0.85f), Offset(w * 0.06f, h * 0.1f), Size(w * 0.16f, h * 0.05f), CornerRadius(h * 0.02f))
    }
    // The highlighted app's name above the rows.
    drawRoundRect(ink.copy(alpha = 0.6f), Offset(w * 0.06f, h * 0.2f), Size(w * 0.26f, h * 0.035f), CornerRadius(h * 0.02f))

    // The rows of boxes.
    val (columns, rows) = when (preset.appsLayout) {
        AppsLayout.COMPACT -> 6 to 3
        AppsLayout.LARGE -> 3 to 2
        AppsLayout.CAROUSEL -> 3 to 1
        else -> 5 to 2
    }
    val side = w * 0.06f
    val gap = w * 0.02f
    val visibleColumns = if (preset.appsLayout == AppsLayout.CAROUSEL) columns + 0.4f else columns.toFloat()
    val boxW = (w - side - gap * (visibleColumns - 1f) - if (preset.appsLayout == AppsLayout.CAROUSEL) 0f else side) / visibleColumns
    val boxH = boxW * 9f / 16f
    val top = if (preset.appsLayout == AppsLayout.CAROUSEL) h * 0.42f else h * 0.32f
    val palette = listOf(Color(0xFFE50914), Color(0xFF1565C0), Color(0xFF2E7D32), Color(0xFF7B1FA2), Color(0xFFEF6C00), Color(0xFF00838F))
    for (r in 0 until rows) {
        for (c in 0 until columns + if (preset.appsLayout == AppsLayout.CAROUSEL) 1 else 0) {
            var x = side + c * (boxW + gap)
            var y = top + r * (boxH + gap * 1.4f)
            if (y + boxH > h - h * 0.02f) continue
            var bw = boxW
            var bh = boxH
            val focus = r == 0 && c == 0
            if (focus) {
                // The selected box, grown by the look's focus zoom.
                val grow = preset.focusZoom.scale
                x -= bw * (grow - 1f) / 2f; y -= bh * (grow - 1f) / 2f
                bw *= grow; bh *= grow
            }
            val corner = CornerRadius(bh * 0.14f)
            val color = palette[(r * columns + c) % palette.size]
            if (preset.tileStyle == TileStyle.GLASS) {
                drawRoundRect((if (light) Color.White.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.16f)), Offset(x, y), Size(bw, bh), corner)
                drawRoundRect(Color.White.copy(alpha = if (light) 0.8f else 0.3f), Offset(x, y), Size(bw, bh), corner, style = Stroke(width = 1f))
                drawCircle(color, radius = bh * 0.2f, center = Offset(x + bw / 2f, y + bh / 2f))
            } else {
                drawRoundRect(Brush.verticalGradient(listOf(color, color.copy(red = color.red * 0.6f, green = color.green * 0.6f, blue = color.blue * 0.6f)), startY = y, endY = y + bh), Offset(x, y), Size(bw, bh), corner)
            }
            if (focus) drawRoundRect(Color.White, Offset(x, y), Size(bw, bh), corner, style = Stroke(width = 2f))
        }
    }
}
