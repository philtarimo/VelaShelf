package com.example.velashelf.data

import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.ColorUtils
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.abs
import kotlin.math.max

/**
 * Composes tvOS-style home cards: every card is a full-bleed 16:9 slab of the app's own colour,
 * never a small logo floating on glass.
 *
 *  - Leanback banner       → cover-cropped, any transparent area filled with a colour from the art.
 *  - Adaptive icon         → its background layer stretched edge to edge, foreground logo centred.
 *  - Legacy "plate" icon   → card flooded with the plate's rim colour so the icon melts into it.
 *  - Legacy glyph icon     → card flooded with a deep shade of the glyph's dominant colour.
 */
internal object CardArt {
    const val WIDTH = 512
    const val HEIGHT = 288

    private const val SAMPLE = 48
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /**
     * @param label the app's name: apps with no TV banner (mostly phone apps) get a card with
     *   their icon and name on a gradient of their colour, so they look as finished as TV apps.
     */
    fun compose(banner: Drawable?, icon: Drawable?, seed: Int, label: String? = null, iconShape: IconShape = IconShape.ROUNDED): Bitmap? {
        if (banner == null && icon == null) return null
        val out = createBitmap(WIDTH, HEIGHT)
        val canvas = Canvas(out)
        // Some apps set their square icon as the "banner"; cover-cropping that would cut the logo
        // off top and bottom, so treat it as an icon instead.
        val wideBanner = banner?.takeIf { icon == null || it.intrinsicWidth >= it.intrinsicHeight * 1.3f }
        val drawn = when {
            wideBanner != null -> drawBanner(canvas, wideBanner, seed)
            icon != null && !label.isNullOrBlank() -> drawNamedIcon(canvas, icon, label, seed, iconShape)
            icon != null -> drawAdaptive(canvas, icon, seed) || drawIcon(canvas, icon, seed)
            else -> false
        }
        if (!drawn) return null
        drawSheen(canvas)
        return out
    }

    /** Cover-crops a picture the user chose into a card of [width] × [height]. */
    fun cover(source: Bitmap, width: Int = WIDTH, height: Int = HEIGHT): Bitmap {
        val out = createBitmap(width, height)
        val canvas = Canvas(out)
        val scale = max(width / source.width.toFloat(), height / source.height.toFloat())
        val dw = source.width * scale
        val dh = source.height * scale
        val left = (width - dw) / 2f
        val top = (height - dh) / 2f
        canvas.drawBitmap(source, null, RectF(left, top, left + dw, top + dh), bitmapPaint)
        return out
    }

    private fun drawBanner(canvas: Canvas, banner: Drawable, seed: Int): Boolean {
        val w = banner.intrinsicWidth.takeIf { it > 0 } ?: 320
        val h = banner.intrinsicHeight.takeIf { it > 0 } ?: 180
        val scale = max(WIDTH / w.toFloat(), HEIGHT / h.toFloat()).coerceIn(1f, 4f)
        val bmp = banner.toBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
        canvas.drawColor(analyze(bmp).backdrop(seed))
        // Cover-crop into the card.
        val cover = max(WIDTH / bmp.width.toFloat(), HEIGHT / bmp.height.toFloat())
        val dw = bmp.width * cover
        val dh = bmp.height * cover
        val left = (WIDTH - dw) / 2f
        val top = (HEIGHT - dh) / 2f
        canvas.drawBitmap(bmp, null, RectF(left, top, left + dw, top + dh), bitmapPaint)
        return true
    }

    private fun drawAdaptive(canvas: Canvas, icon: Drawable, seed: Int): Boolean {
        if (Build.VERSION.SDK_INT < 26 || icon !is AdaptiveIconDrawable) return false
        val bg = icon.background ?: return false
        val fg = icon.foreground ?: return false

        // A foreground that is opaque right to its edge is full-bleed artwork, not a logo; blowing
        // it up would leave hard seams, so let the plate path handle the masked icon instead.
        val fgStats = analyze(fg.toBitmap(108, 108))
        if (fgStats.edgeOpacity > 0.5f) return false

        val bgBounds = Rect(bg.bounds)
        val fgBounds = Rect(fg.bounds)
        try {
            // Some icons (clocks, calendars) paint part of the logo into the background layer.
            val plate = embeddedArt(bg.toBitmap(108, 108))
            val content = max(fgStats.contentHeight, plate?.height ?: 0f)
            // 108dp layer with a 66dp safe zone: at 1.4x card height a normal logo fills most of the
            // card. Logos that overflow the safe zone are shrunk so they still fit with a margin.
            val fit = if (content > 0f) HEIGHT * 0.8f / content else Float.MAX_VALUE
            val size = minOf(HEIGHT * 1.4f, fit).toInt()
            val left = (WIDTH - size) / 2
            val top = (HEIGHT - size) / 2
            if (plate != null) {
                // Flood with the layer's own edge colour and keep it registered with the foreground.
                canvas.drawColor(plate.color)
                bg.setBounds(left, top, left + size, top + size)
            } else {
                canvas.drawColor(fgStats.backdrop(seed)) // shows through if the background is transparent
                bg.setBounds(0, (HEIGHT - WIDTH) / 2, WIDTH, (HEIGHT + WIDTH) / 2)
            }
            bg.draw(canvas)
            fg.setBounds(left, top, left + size, top + size)
            // Fade the layer's left/right edges so long shadows don't end in a hard vertical seam.
            val l = left.toFloat()
            val r = (left + size).toFloat()
            val layer = canvas.saveLayer(l, 0f, r, HEIGHT.toFloat(), null)
            fg.draw(canvas)
            val fade = Paint().apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                shader = LinearGradient(
                    l, 0f, r, 0f,
                    intArrayOf(0x00000000, 0xFF000000.toInt(), 0xFF000000.toInt(), 0x00000000),
                    floatArrayOf(0f, 0.14f, 0.86f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(l, 0f, r, HEIGHT.toFloat(), fade)
            canvas.restoreToCount(layer)
        } finally {
            bg.bounds = bgBounds
            fg.bounds = fgBounds
        }
        return true
    }

    private fun drawIcon(canvas: Canvas, icon: Drawable, seed: Int): Boolean {
        val bmp = icon.toBitmap(256, 256)
        canvas.drawColor(analyze(bmp).backdrop(seed))
        val size = HEIGHT * 0.64f
        val left = (WIDTH - size) / 2f
        val top = (HEIGHT - size) / 2f
        canvas.drawBitmap(bmp, null, RectF(left, top, left + size, top + size), bitmapPaint)
        return true
    }

    /** The app's icon on the left and its name beside it, on a gradient of the icon's colour. */
    private fun drawNamedIcon(canvas: Canvas, icon: Drawable, label: String, seed: Int, iconShape: IconShape): Boolean {
        val bmp = icon.toBitmap(256, 256)
        val base = analyze(bmp).backdrop(seed)
        canvas.drawRect(
            0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                    ColorUtils.blendARGB(base, Color.WHITE, 0.14f), ColorUtils.blendARGB(base, Color.BLACK, 0.38f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        // Icon, with a soft shadow so it sits on the card.
        val size = HEIGHT * 0.46f
        val left = WIDTH * 0.08f
        val top = (HEIGHT - size) / 2f
        // In the viewer's Icon Shape (Settings > Appearance), on a soft shadow so it sits on the card.
        val rect = RectF(left, top, left + size, top + size)
        val outline = iconOutline(iconShape, rect)
        canvas.drawPath(outline, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.blendARGB(base, Color.BLACK, 0.2f)
            setShadowLayer(14f, 0f, 5f, 0x55000000)
        })
        canvas.save()
        canvas.clipPath(outline)
        canvas.drawBitmap(bmp, null, rect, bitmapPaint)
        canvas.restore()

        // Name: up to two lines, shrinking a little to fit before it gives up with "…".
        val light = ColorUtils.calculateLuminance(base) > 0.55
        val textLeft = left + size + WIDTH * 0.06f
        val width = (WIDTH - textLeft - WIDTH * 0.06f).toInt().coerceAtLeast(1)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (light) 0xFF1A1A1E.toInt() else Color.WHITE
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        var layout: StaticLayout
        var textSize = 46f
        while (true) {
            paint.textSize = textSize
            layout = StaticLayout.Builder.obtain(label, 0, label.length, paint, width)
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setLineSpacing(0f, 0.95f)
                .build()
            val fits = layout.lineCount < 2 || layout.getEllipsisCount(layout.lineCount - 1) == 0
            if (fits || textSize <= 32f) break
            textSize -= 4f
        }
        canvas.save()
        canvas.translate(textLeft, (HEIGHT - layout.height) / 2f)
        layout.draw(canvas)
        canvas.restore()
        return true
    }

    /** [shape] as a path filling [rect]; the same proportions as the shapes used elsewhere on Home. */
    private fun iconOutline(shape: IconShape, rect: RectF): Path {
        val s = rect.width()
        // Corner radii as shares of the icon's size: top left, top right, bottom right, bottom left.
        val corners = when (shape) {
            IconShape.ROUNDED -> floatArrayOf(0.22f, 0.22f, 0.22f, 0.22f)
            IconShape.CIRCLE -> floatArrayOf(0.5f, 0.5f, 0.5f, 0.5f)
            IconShape.SOFT -> floatArrayOf(0.34f, 0.34f, 0.34f, 0.34f)
            IconShape.SQUARE -> floatArrayOf(0.08f, 0.08f, 0.08f, 0.08f)
            IconShape.LEAF -> floatArrayOf(0.5f, 0.12f, 0.5f, 0.12f)
        }
        val radii = FloatArray(8) { i -> corners[i / 2] * s }
        return Path().apply { addRoundRect(rect, radii, Path.Direction.CW) }
    }

    /** Soft top-light / bottom-shade so flat colour reads as a physical card. */
    private fun drawSheen(canvas: Canvas) {
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, HEIGHT.toFloat(),
                intArrayOf(0x1AFFFFFF, 0x00FFFFFF, 0x00000000, 0x12000000),
                floatArrayOf(0f, 0.4f, 0.65f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paint)
    }

    private class Stats(
        val coverage: Float,
        val edgeOpacity: Float,
        /** Height of the visible content as a fraction of the artwork's height. */
        val contentHeight: Float,
        val dominant: Int?,
        val rim: Int?,
    ) {
        /** The colour to flood the card with behind this artwork. */
        fun backdrop(seed: Int): Int = when {
            dominant == null -> seeded(seed)
            // Solid plate / opaque art: continue its outer colour so the art melts into the card.
            coverage > 0.6f && rim != null -> rim
            else -> contrastOf(dominant, seed)
        }
    }

    private fun sample(source: Bitmap): IntArray {
        val small = source.scale(SAMPLE, SAMPLE)
        val px = IntArray(SAMPLE * SAMPLE)
        small.getPixels(px, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE)
        if (small !== source) small.recycle()
        return px
    }

    private class PlateArt(val color: Int, val height: Float)

    /**
     * Detects a layer that is a single flat colour at its edges but has a shape drawn inside it.
     * Returns that edge colour and the shape's height (fraction of the layer), or null when the
     * layer is plain or a gradient and can simply be stretched across the card.
     */
    private fun embeddedArt(layer: Bitmap): PlateArt? {
        val px = sample(layer)
        val edge = Buckets()
        for (y in 0 until SAMPLE) {
            for (x in 0 until SAMPLE) {
                if (x != 0 && y != 0 && x != SAMPLE - 1 && y != SAMPLE - 1) continue
                val c = px[y * SAMPLE + x]
                if (Color.alpha(c) < 250) return null
                edge.add(c)
            }
        }
        val color = edge.mode() ?: return null
        if (edge.modeShare() < 0.85f) return null
        var differing = 0
        var minY = SAMPLE
        var maxY = -1
        for (y in 0 until SAMPLE) {
            for (x in 0 until SAMPLE) {
                val c = px[y * SAMPLE + x]
                val d = abs(Color.red(c) - Color.red(color)) + abs(Color.green(c) - Color.green(color)) +
                    abs(Color.blue(c) - Color.blue(color))
                if (d > 48) {
                    differing++
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (differing < px.size * 0.03f) return null
        return PlateArt(color, (maxY - minY + 1) / SAMPLE.toFloat())
    }

    private fun analyze(source: Bitmap): Stats {
        val px = sample(source)

        val all = Buckets()
        val rim = Buckets()
        var opaque = 0
        var edgeOpaque = 0
        var edgeTotal = 0
        var minY = SAMPLE
        var maxY = -1

        fun at(x: Int, y: Int) = px[y * SAMPLE + x]

        for (y in 0 until SAMPLE) {
            for (x in 0 until SAMPLE) {
                val c = at(x, y)
                val a = Color.alpha(c)
                val edge = x == 0 || y == 0 || x == SAMPLE - 1 || y == SAMPLE - 1
                if (edge) {
                    edgeTotal++
                    if (a > 200) edgeOpaque++
                }
                if (a >= 128) {
                    opaque++
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                if (a >= 250) all.add(c)
            }
        }
        // Rim = outermost solid pixel of every row and column, from both directions.
        for (i in 0 until SAMPLE) {
            (0 until SAMPLE).firstOrNull { Color.alpha(at(it, i)) >= 250 }?.let { rim.add(at(it, i)) }
            (SAMPLE - 1 downTo 0).firstOrNull { Color.alpha(at(it, i)) >= 250 }?.let { rim.add(at(it, i)) }
            (0 until SAMPLE).firstOrNull { Color.alpha(at(i, it)) >= 250 }?.let { rim.add(at(i, it)) }
            (SAMPLE - 1 downTo 0).firstOrNull { Color.alpha(at(i, it)) >= 250 }?.let { rim.add(at(i, it)) }
        }
        return Stats(
            coverage = opaque / px.size.toFloat(),
            edgeOpacity = edgeOpaque / edgeTotal.toFloat(),
            contentHeight = if (maxY >= minY) (maxY - minY + 1) / SAMPLE.toFloat() else 0f,
            dominant = all.mode(),
            rim = rim.mode(),
        )
    }

    /** 12-bit colour histogram; [mode] is the average colour of the fullest bucket. */
    private class Buckets {
        private val count = IntArray(4096)
        private val r = IntArray(4096)
        private val g = IntArray(4096)
        private val b = IntArray(4096)

        private var total = 0

        /** Fraction of all added colours that fell in the fullest bucket. */
        fun modeShare(): Float = if (total == 0) 0f else (count.maxOrNull() ?: 0) / total.toFloat()

        fun add(c: Int) {
            val i = (Color.red(c) shr 4 shl 8) or (Color.green(c) shr 4 shl 4) or (Color.blue(c) shr 4)
            total++
            count[i]++
            r[i] += Color.red(c)
            g[i] += Color.green(c)
            b[i] += Color.blue(c)
        }

        fun mode(): Int? {
            var best = -1
            for (i in count.indices) if (count[i] > 0 && (best < 0 || count[i] > count[best])) best = i
            if (best < 0) return null
            val n = count[best]
            return Color.rgb(r[best] / n, g[best] / n, b[best] / n)
        }
    }

    /** A backdrop in the logo's own hue that the logo still stands out against. */
    private fun contrastOf(color: Int, seed: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        return when {
            hsv[2] < 0.25f -> Color.HSVToColor(floatArrayOf(hsv[0], minOf(hsv[1], 0.08f), 0.93f)) // dark logo → light card
            hsv[1] < 0.15f -> seeded(seed) // white / grey logo carries no hue of its own
            else -> Color.HSVToColor(floatArrayOf(hsv[0], minOf(1f, hsv[1] * 1.05f), hsv[2] * 0.42f))
        }
    }

    /** Stable per-app colour for artwork that has none to borrow. */
    private fun seeded(seed: Int): Int =
        Color.HSVToColor(floatArrayOf((abs(seed.toLong()) % 360).toFloat(), 0.58f, 0.52f))
}
