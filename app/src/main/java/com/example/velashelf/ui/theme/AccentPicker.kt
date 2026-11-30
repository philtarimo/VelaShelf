package com.example.velashelf.ui.theme

import androidx.core.graphics.scale
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** Derives the UI accent from the wallpaper: its most vivid broad colour, toned for the theme. */
object AccentPicker {

    fun fromColors(colors: List<Color>, light: Boolean): Color? =
        pick(colors.map { it.toArgb() }, light)

    fun fromBitmap(bitmap: Bitmap, light: Boolean): Color? {
        val small = bitmap.scale(16, 9)
        val pixels = IntArray(16 * 9)
        small.getPixels(pixels, 0, 16, 0, 0, 16, 9)
        if (small !== bitmap) small.recycle()
        return pick(pixels.toList(), light)
    }

    private fun pick(argb: List<Int>, light: Boolean): Color? {
        val hsv = FloatArray(3)
        var best: FloatArray? = null
        var bestScore = -1f
        for (c in argb) {
            android.graphics.Color.colorToHSV(c, hsv)
            val score = hsv[1] * (0.3f + hsv[2])
            if (score > bestScore) {
                bestScore = score
                best = hsv.copyOf()
            }
        }
        val pick = best ?: return null
        // Grey wallpapers have no colour worth borrowing; fall back to the neutral theme.
        if (pick[1] < 0.15f) return null
        val toned = floatArrayOf(
            pick[0],
            pick[1].coerceIn(0.45f, 0.8f),
            if (light) pick[2].coerceIn(0.45f, 0.62f) else pick[2].coerceIn(0.7f, 0.95f),
        )
        return Color(android.graphics.Color.HSVToColor(toned))
    }
}
