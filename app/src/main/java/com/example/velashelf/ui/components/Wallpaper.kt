package com.example.velashelf.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import com.example.velashelf.data.Wallpaper
import kotlin.math.max
import kotlin.math.roundToInt

/** What the app background is painted with: a vertical gradient, optionally under a photo. */
@Immutable
class WallpaperPaint(val colors: List<Color>, val image: ImageBitmap? = null)

val LocalWallpaper = staticCompositionLocalOf { WallpaperPaint(Wallpaper.MIDNIGHT.colors) }

/** Paints the wallpaper over [area], anchored at the current origin. */
fun DrawScope.drawWallpaper(wallpaper: WallpaperPaint, area: Size) {
    drawRect(Brush.verticalGradient(wallpaper.colors, startY = 0f, endY = area.height), size = area)
    val image = wallpaper.image ?: return
    // Cover-crop the photo, then dim it so white text and glass stay readable.
    val scale = max(area.width / image.width, area.height / image.height)
    val srcW = (area.width / scale).roundToInt().coerceIn(1, image.width)
    val srcH = (area.height / scale).roundToInt().coerceIn(1, image.height)
    drawImage(
        image = image,
        srcOffset = IntOffset((image.width - srcW) / 2, (image.height - srcH) / 2),
        srcSize = IntSize(srcW, srcH),
        dstSize = IntSize(area.width.roundToInt(), area.height.roundToInt()),
    )
    drawRect(Color.Black.copy(alpha = 0.45f), size = area)
}

