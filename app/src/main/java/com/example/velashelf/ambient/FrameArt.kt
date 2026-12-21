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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** What the surface of the moulding is: a wood with its own grain, or paint / lacquer. */
private enum class Surface { WALNUT, OAK, PAINT }

/** How one frame finish looks. All four share the same carved moulding; this is what differs. */
private class Finish(
    /** The mid colour of the moulding. */
    val base: Color,
    val dark: Color,
    val light: Color,
    val surface: Surface,
    /** How bright the faces turned to the light get (white over the colour). */
    val highlight: Float,
    /** How dark the faces turned away get (black over the colour). */
    val shadow: Float,
    /** The sheen along each piece: satin oil on wood, a little brighter on lacquer. */
    val gleam: Float,
)

private fun finishOf(style: FrameStyle): Finish? = when (style) {
    // Walnut: dark 22,13,8 · mid 58,36,22 · light 96,64,40. Strong grain, satin oil.
    FrameStyle.WOOD -> Finish(Color(0xFF3A2416), Color(0xFF160D08), Color(0xFF604028), Surface.WALNUT, highlight = 0.15f, shadow = 0.42f, gleam = 0.09f)
    // Oak: honey mid tone, its grain softer and more open, with the small flecks oak has.
    FrameStyle.OAK -> Finish(Color(0xFFA9773F), Color(0xFF6B4423), Color(0xFFD9AE74), Surface.OAK, highlight = 0.13f, shadow = 0.36f, gleam = 0.08f)
    // Black: satin lacquer, so the carving shows mostly through its highlights.
    FrameStyle.BLACK -> Finish(Color(0xFF19191C), Color(0xFF050506), Color(0xFF4A4A52), Surface.PAINT, highlight = 0.20f, shadow = 0.34f, gleam = 0.12f)
    // White: warm painted white; the carving shows through soft grey shade.
    FrameStyle.WHITE -> Finish(Color(0xFFEFEBE3), Color(0xFFB9B2A4), Color(0xFFFFFFFF), Surface.PAINT, highlight = 0.10f, shadow = 0.20f, gleam = 0.05f)
    FrameStyle.TV -> null
}

/**
 * A picture frame of [width] round the edge of the screen, drawn like real moulding: four pieces
 * mitred at the corners with a thin seam, the grain (for wood) running along each piece and so
 * changing direction at each joint, a carved profile (flat top, cove, small inner bead, drop to
 * the lip) lit from the top left, a sheen along each piece, and a soft shadow cast onto what's
 * inside. Draws nothing for "Your TV's Frame".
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
        piece(top, finish, seed + 1, horizontal = true, length = w, f = f, outerAtStart = true, light = 0.06f)
        piece(left, finish, seed + 2, horizontal = false, length = h, f = f, outerAtStart = true, light = 0.03f)
        piece(bottom, finish, seed + 3, horizontal = true, length = w, f = f, outerAtStart = false, light = -0.12f)
        piece(right, finish, seed + 4, horizontal = false, length = h, f = f, outerAtStart = false, light = -0.08f)

        // The mitre joins: a thin dark seam with a hair of light beside it.
        val seam = maxOf(1f, f * 0.012f)
        listOf(
            Offset(0f, 0f) to Offset(f, f), Offset(w, 0f) to Offset(w - f, f),
            Offset(0f, h) to Offset(f, h - f), Offset(w, h) to Offset(w - f, h - f),
        ).forEach { (a, b) ->
            drawLine(finish.dark.copy(alpha = 0.85f), a, b, strokeWidth = seam, cap = StrokeCap.Round)
            drawLine(finish.light.copy(alpha = 0.14f), a + Offset(1.5f, 0f), b + Offset(1.5f, 0f), strokeWidth = seam * 0.6f)
        }

        // The inner lip's edge: a thin dark rebate where the frame meets the mat or picture.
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
 * How the carved moulding's surface tilts at [v], from the outer edge (0) to the inner lip (1):
 * -1 faces the outer edge, +1 faces the picture, 0 faces straight out of the screen.
 * Flat top, then a cove (a groove), a small inner bead, and a steep drop to a narrow lip.
 */
private fun carvedTilt(v: Float): Float {
    fun t(a: Float, b: Float) = ((v - a) / (b - a)).coerceIn(0f, 1f)
    return when {
        v < 0.035f -> -1f                                   // rounded outer edge
        v < 0.48f -> -0.06f                                 // flat top, a hair of slope
        v < 0.50f -> 0.5f                                   // the edge where the cove begins
        v < 0.70f -> 0.85f * cos(t(0.50f, 0.70f) * PI.toFloat())  // cove: dips, then rises
        v < 0.72f -> 0f                                     // fillet
        v < 0.84f -> -0.9f * cos(t(0.72f, 0.84f) * PI.toFloat())  // bead: rises, then falls
        v < 0.92f -> 1f                                     // the drop
        else -> 0f                                          // lip
    }
}

/** Shadow where the carving is deep: the bottom of the cove and the lip under the drop. */
private fun carvedDepth(v: Float): Float = when {
    v in 0.55f..0.65f -> 0.14f
    v >= 0.92f -> 0.28f
    else -> 0f
}

/**
 * One piece of moulding, drawn in its own terms (u along its [length], v across its width [f]):
 * the colour, the grain or paint texture, the carved profile lit from the top left (the top and
 * left pieces get the light from their outer edge, the bottom and right ones from the picture
 * side), how much of the room's [light] this side catches, then a sheen along the length.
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
    val random = Random(seed)
    val across = if (horizontal) size.height else size.width
    val band = if (outerAtStart) 0f else across - f
    fun at(u: Float, v: Float) = if (horizontal) Offset(u, v) else Offset(v, u)
    fun streak(v0: Float, amp: Float, waveLength: Float, color: Color, width: Float) {
        val wave = 2f * PI.toFloat() / waveLength
        val phase = random.nextFloat() * 6.28f
        val path = Path()
        at(0f, v0).let { path.moveTo(it.x, it.y) }
        var u = 0f
        while (u <= length) {
            u += f * 0.5f
            val v = v0 + sin(u * wave + phase) * amp + sin(u * wave * 2.7f + phase * 1.7f) * amp * 0.35f
            at(u, v).let { path.lineTo(it.x, it.y) }
        }
        drawPath(path, color, style = Stroke(width = width))
    }

    when (finish.surface) {
        Surface.WALNUT -> {
            // Broad colour runs first, as in a real board, then tight, mostly dark grain lines.
            repeat(7) {
                val dark = random.nextFloat() < 0.6f
                streak(
                    band + random.nextFloat() * f, f * (0.03f + random.nextFloat() * 0.05f), length * (0.3f + random.nextFloat() * 0.6f),
                    (if (dark) finish.dark else finish.light).copy(alpha = 0.16f + random.nextFloat() * 0.14f),
                    f * (0.08f + random.nextFloat() * 0.18f),
                )
            }
            repeat((f / 1.3f).toInt().coerceIn(18, 130)) {
                val dark = random.nextFloat() < 0.72f
                streak(
                    band + random.nextFloat() * f, f * (0.015f + random.nextFloat() * 0.04f), length * (0.2f + random.nextFloat() * 0.5f),
                    if (dark) finish.dark.copy(alpha = 0.28f + random.nextFloat() * 0.34f) else finish.light.copy(alpha = 0.12f + random.nextFloat() * 0.16f),
                    0.6f + random.nextFloat() * f * 0.03f,
                )
            }
        }
        Surface.OAK -> {
            // Oak: gentler colour runs, more open grain, and short flecks along it.
            repeat(6) {
                val dark = random.nextFloat() < 0.5f
                streak(
                    band + random.nextFloat() * f, f * (0.04f + random.nextFloat() * 0.06f), length * (0.3f + random.nextFloat() * 0.6f),
                    (if (dark) finish.dark else finish.light).copy(alpha = 0.10f + random.nextFloat() * 0.12f),
                    f * (0.08f + random.nextFloat() * 0.2f),
                )
            }
            repeat((f / 2f).toInt().coerceIn(12, 90)) {
                val dark = random.nextFloat() < 0.65f
                streak(
                    band + random.nextFloat() * f, f * (0.02f + random.nextFloat() * 0.05f), length * (0.2f + random.nextFloat() * 0.5f),
                    if (dark) finish.dark.copy(alpha = 0.16f + random.nextFloat() * 0.24f) else finish.light.copy(alpha = 0.12f + random.nextFloat() * 0.16f),
                    0.6f + random.nextFloat() * f * 0.025f,
                )
            }
            repeat((length / (f * 0.35f)).toInt().coerceIn(20, 400)) {
                val u = random.nextFloat() * length
                val v = band + random.nextFloat() * f
                val run = f * (0.12f + random.nextFloat() * 0.3f)
                drawLine(finish.dark.copy(alpha = 0.14f + random.nextFloat() * 0.18f), at(u, v), at(u + run, v), strokeWidth = 0.8f + random.nextFloat() * 0.8f)
            }
        }
        Surface.PAINT -> {
            // Paint or lacquer: only faint brush marks along the piece.
            repeat((f / 3f).toInt().coerceIn(8, 40)) {
                val dark = random.nextFloat() < 0.5f
                streak(
                    band + random.nextFloat() * f, f * 0.01f, length * (0.4f + random.nextFloat() * 0.6f),
                    (if (dark) finish.dark else finish.light).copy(alpha = 0.03f + random.nextFloat() * 0.04f),
                    f * (0.02f + random.nextFloat() * 0.06f),
                )
            }
        }
    }

    // The profile across the piece, sampled finely so the cove and bead read as carved edges.
    val steps = 64
    val stops = Array(steps + 1) { i ->
        val v = i.toFloat() / steps
        val tilt = carvedTilt(v)
        val lit = if (outerAtStart) -tilt else tilt * 0.6f
        val shade = if (lit >= 0f) Color.White.copy(alpha = finish.highlight * lit + if (lit > 0.75f) finish.highlight * 0.45f else 0f)
        else Color.Black.copy(alpha = (finish.shadow * -lit).coerceAtMost(0.5f))
        val depth = carvedDepth(v) * (finish.shadow / 0.42f)
        val color = if (depth > 0f && lit < 0.3f) Color.Black.copy(alpha = (shade.alpha + depth).coerceAtMost(0.7f)) else shade
        (if (outerAtStart) v else 1f - v) to color
    }.let { if (outerAtStart) it else it.reversedArray() }
    drawRect(
        if (horizontal) Brush.verticalGradient(*stops, startY = band, endY = band + f)
        else Brush.horizontalGradient(*stops, startX = band, endX = band + f),
    )

    // How much of the room's light this side catches.
    drawRect(if (light >= 0) Color.White.copy(alpha = light) else Color.Black.copy(alpha = -light))

    // The sheen: a soft, broad highlight along the length, strongest towards the top left.
    val gleam = if (outerAtStart) finish.gleam else finish.gleam * 0.45f
    val sheenStops = arrayOf(0f to Color.Transparent, 0.28f to Color.White.copy(alpha = gleam), 0.55f to Color.Transparent, 1f to Color.Transparent)
    drawRect(if (horizontal) Brush.horizontalGradient(*sheenStops, startX = 0f, endX = length) else Brush.verticalGradient(*sheenStops, startY = 0f, endY = length))
}
