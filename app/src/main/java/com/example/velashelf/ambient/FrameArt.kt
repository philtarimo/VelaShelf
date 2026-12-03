package com.example.velashelf.ambient

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import com.example.velashelf.data.FrameStyle
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** How one frame finish looks: its colours, and whether it has a wood grain. */
private class Finish(
    val base: Color,
    val dark: Color,
    val light: Color,
    val grain: Boolean,
    /** How strongly the moulding's shape (lit edge, shaded lip) shows. */
    val relief: Float,
)

private fun finishOf(style: FrameStyle): Finish? = when (style) {
    FrameStyle.WOOD -> Finish(Color(0xFF5E3820), Color(0xFF2E1A0D), Color(0xFF9A6A43), grain = true, relief = 1f)
    FrameStyle.OAK -> Finish(Color(0xFFB2814F), Color(0xFF7A5130), Color(0xFFE0B887), grain = true, relief = 0.9f)
    FrameStyle.BLACK -> Finish(Color(0xFF1C1C1F), Color(0xFF060607), Color(0xFF4A4A50), grain = false, relief = 1f)
    FrameStyle.WHITE -> Finish(Color(0xFFF1EEE7), Color(0xFFC9C3B6), Color(0xFFFFFFFF), grain = false, relief = 0.7f)
    FrameStyle.TV -> null
}

/**
 * A picture frame of [width] round the edge of the screen, drawn like real moulding: four pieces
 * mitred at the corners, the grain (for wood) running along each piece, a profile with a lit outer
 * edge and a shaded inner lip, light from the top left, and a soft shadow cast onto what's inside.
 * Draws nothing for "Your TV's Frame".
 */
@Composable
fun FrameArt(style: FrameStyle, width: Dp, modifier: Modifier = Modifier) {
    val finish = finishOf(style) ?: return
    // The grain is the same every time for a frame style, like one piece of wood.
    val seed = style.ordinal * 7919
    Canvas(modifier) {
        val f = width.toPx()
        val w = size.width
        val h = size.height
        // The four pieces, each a trapezoid meeting the next at a 45° mitre.
        val top = Path().apply { moveTo(0f, 0f); lineTo(w, 0f); lineTo(w - f, f); lineTo(f, f); close() }
        val bottom = Path().apply { moveTo(0f, h); lineTo(w, h); lineTo(w - f, h - f); lineTo(f, h - f); close() }
        val left = Path().apply { moveTo(0f, 0f); lineTo(f, f); lineTo(f, h - f); lineTo(0f, h); close() }
        val right = Path().apply { moveTo(w, 0f); lineTo(w - f, f); lineTo(w - f, h - f); lineTo(w, h); close() }

        // Light falls from the top left: the top and left pieces catch it, the others are in shade.
        piece(top, finish, seed + 1, horizontal = true, length = w, f = f, outerAtStart = true, light = 0.10f)
        piece(left, finish, seed + 2, horizontal = false, length = h, f = f, outerAtStart = true, light = 0.06f)
        piece(bottom, finish, seed + 3, horizontal = true, length = w, f = f, outerAtStart = false, light = -0.12f)
        piece(right, finish, seed + 4, horizontal = false, length = h, f = f, outerAtStart = false, light = -0.08f)

        // The mitre joins: a fine dark seam with a hair of light beside it.
        val seam = Stroke(width = maxOf(1f, f * 0.025f))
        listOf(
            Offset(0f, 0f) to Offset(f, f), Offset(w, 0f) to Offset(w - f, f),
            Offset(0f, h) to Offset(f, h - f), Offset(w, h) to Offset(w - f, h - f),
        ).forEach { (a, b) ->
            drawLine(finish.dark.copy(alpha = 0.55f), a, b, strokeWidth = seam.width, cap = StrokeCap.Round)
            drawLine(finish.light.copy(alpha = 0.18f), a + Offset(1.5f, 0f), b + Offset(1.5f, 0f), strokeWidth = seam.width * 0.6f)
        }

        // The outer edge catches the light; the inner lip is a thin dark rebate.
        drawRect(finish.light.copy(alpha = 0.25f * finish.relief), style = Stroke(width = maxOf(1f, f * 0.04f)))
        drawRect(
            finish.dark.copy(alpha = 0.7f),
            topLeft = Offset(f - 1f, f - 1f),
            size = Size(w - 2 * f + 2f, h - 2 * f + 2f),
            style = Stroke(width = maxOf(1.5f, f * 0.05f)),
        )

        // The frame's shadow on the mat or picture, deeper under the top and left pieces.
        val s = f * 0.35f
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.38f), Color.Transparent), startY = f, endY = f + s), Offset(f, f), Size(w - 2 * f, s))
        drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.30f), Color.Transparent), startX = f, endX = f + s), Offset(f, f), Size(s, h - 2 * f))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.16f)), startY = h - f - s * 0.6f, endY = h - f), Offset(f, h - f - s * 0.6f), Size(w - 2 * f, s * 0.6f))
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.14f)), startX = w - f - s * 0.6f, endX = w - f), Offset(w - f - s * 0.6f, f), Size(s * 0.6f, h - 2 * f))
    }
}

/**
 * One piece of moulding: its colour, its grain along [length], the profile across its width
 * (lit near the outer edge, rounding down into a shaded lip), and how much light it catches.
 */
private fun DrawScope.piece(
    shape: Path,
    finish: Finish,
    seed: Int,
    horizontal: Boolean,
    length: Float,
    f: Float,
    outerAtStart: Boolean,
    light: Float,
) = clipPath(shape) {
    drawRect(finish.base)
    if (finish.grain) grain(finish, seed, horizontal, length, f, outerAtStart)
    else sheen(finish, horizontal, length, f)

    // The profile across the piece: from the outer edge (lit) through a rounded crest to the inner lip (shade).
    val stops = arrayOf(
        0f to finish.light.copy(alpha = 0.22f * finish.relief),
        0.18f to Color.Transparent,
        0.45f to finish.light.copy(alpha = 0.12f * finish.relief),
        0.7f to Color.Transparent,
        1f to finish.dark.copy(alpha = 0.45f * finish.relief),
    ).let { if (outerAtStart) it else it.map { (o, c) -> (1f - o) to c }.reversed().toTypedArray() }
    // For the bottom and right pieces the outer edge is at the far side, at h or w.
    val profile = if (horizontal) {
        Brush.verticalGradient(*stops, startY = if (outerAtStart) 0f else size.height - f, endY = if (outerAtStart) f else size.height)
    } else {
        Brush.horizontalGradient(*stops, startX = if (outerAtStart) 0f else size.width - f, endX = if (outerAtStart) f else size.width)
    }
    drawRect(profile)

    // How much of the room's light this side catches.
    drawRect(if (light >= 0) Color.White.copy(alpha = light) else Color.Black.copy(alpha = -light))
}

/**
 * Wood grain: long, gently wavering lines of darker and lighter wood along the piece, and a few
 * knots. Drawn in the piece's own terms, u along its length and v across it, then placed on screen.
 */
private fun DrawScope.grain(finish: Finish, seed: Int, horizontal: Boolean, length: Float, f: Float, outerAtStart: Boolean) {
    val random = Random(seed)
    // Where this piece's band lies across the screen: at the start (top, left) or the far side.
    val across = if (horizontal) size.height else size.width
    val band = if (outerAtStart) 0f else across - f
    fun at(u: Float, v: Float) = if (horizontal) Offset(u, v) else Offset(v, u)
    val lines = (f / 2.2f).toInt().coerceIn(12, 90)
    repeat(lines) {
        val v0 = band + random.nextFloat() * f
        val amp = f * (0.02f + random.nextFloat() * 0.06f)
        val wave = 2f * PI.toFloat() / (length * (0.15f + random.nextFloat() * 0.5f))
        val phase = random.nextFloat() * 6.28f
        val dark = random.nextFloat() < 0.65f
        val color = (if (dark) finish.dark else finish.light).copy(alpha = 0.10f + random.nextFloat() * 0.22f)
        val path = Path()
        var u = 0f
        at(0f, v0).let { path.moveTo(it.x, it.y) }
        while (u <= length) {
            u += f * 0.6f
            val v = v0 + sin(u * wave + phase) * amp + sin(u * wave * 3.1f + phase * 2f) * amp * 0.3f
            at(u, v).let { path.lineTo(it.x, it.y) }
        }
        drawPath(path, color, style = Stroke(width = 0.6f + random.nextFloat() * f * 0.05f))
    }
    // A few knots: small dark ovals, long along the grain, where it swirls.
    repeat(2 + random.nextInt(3)) {
        val cu = random.nextFloat() * length
        val cv = band + f * (0.25f + random.nextFloat() * 0.5f)
        val r = f * (0.06f + random.nextFloat() * 0.08f)
        fun oval(along: Float, thick: Float, alpha: Float, outline: Boolean) {
            val corner = at(cu - along / 2, cv - thick / 2)
            val ovalSize = if (horizontal) Size(along, thick) else Size(thick, along)
            if (outline) drawOval(finish.dark.copy(alpha = alpha), corner, ovalSize, style = Stroke(width = 1f))
            else drawOval(finish.dark.copy(alpha = alpha), corner, ovalSize)
        }
        oval(r * 3.6f, r * 1.2f, 0.25f, outline = false)
        oval(r * 5.6f, r * 2f, 0.18f, outline = true)
    }
}

/** Painted or lacquered frames: a faint sheen along the piece instead of grain. */
private fun DrawScope.sheen(finish: Finish, horizontal: Boolean, length: Float, f: Float) {
    val brush = if (horizontal) {
        Brush.horizontalGradient(listOf(Color.Transparent, finish.light.copy(alpha = 0.10f), Color.Transparent, finish.light.copy(alpha = 0.06f), Color.Transparent))
    } else {
        Brush.verticalGradient(listOf(Color.Transparent, finish.light.copy(alpha = 0.08f), Color.Transparent, finish.light.copy(alpha = 0.05f), Color.Transparent))
    }
    drawRect(brush)
}
