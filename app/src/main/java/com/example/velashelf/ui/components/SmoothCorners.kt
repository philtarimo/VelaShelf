package com.example.velashelf.ui.components

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

/**
 * A rectangle with continuous ("squircle") corners. An ordinary rounded corner is a quarter
 * circle joined to a straight edge, and the eye catches the point where the curve suddenly
 * starts. Here the curve begins further back and eases in, so edge and corner flow into each
 * other with no visible join: the smooth look of good TV and phone interfaces.
 *
 * The curve is the well-known cubic approximation of a continuous corner: it starts at about
 * 1.53 × [radius] from the corner, so a box needs to be at least about 3 × [radius] across;
 * smaller boxes get a proportionally smaller radius.
 */
class SmoothCornerShape(private val radius: Dp) : Shape {

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = minOf(with(density) { radius.toPx() }, minOf(size.width, size.height) / (2 * START))
        return Outline.Generic(smoothRect(size.width, size.height, r))
    }

    override fun equals(other: Any?) = other is SmoothCornerShape && other.radius == radius
    override fun hashCode() = radius.hashCode()

    companion object {
        private const val START = 1.52866f

        /** The outline of a [w] × [h] box with continuous corners of radius [r], at the origin. */
        fun smoothRect(w: Float, h: Float, r: Float): Path = Path().apply {
            if (r <= 0f) {
                addRect(androidx.compose.ui.geometry.Rect(0f, 0f, w, h))
                return@apply
            }
            moveTo(START * r, 0f)
            // Top edge, then the top-right corner.
            lineTo(w - START * r, 0f)
            cubicTo(w - 1.08849f * r, 0f, w - 0.86840f * r, 0f, w - 0.63149f * r, 0.07491f * r)
            cubicTo(w - 0.37282f * r, 0.16935f * r, w - 0.16935f * r, 0.37282f * r, w - 0.07491f * r, 0.63149f * r)
            cubicTo(w, 0.86840f * r, w, 1.08849f * r, w, START * r)
            // Right edge, then the bottom-right corner.
            lineTo(w, h - START * r)
            cubicTo(w, h - 1.08849f * r, w, h - 0.86840f * r, w - 0.07491f * r, h - 0.63149f * r)
            cubicTo(w - 0.16935f * r, h - 0.37282f * r, w - 0.37282f * r, h - 0.16935f * r, w - 0.63149f * r, h - 0.07491f * r)
            cubicTo(w - 0.86840f * r, h, w - 1.08849f * r, h, w - START * r, h)
            // Bottom edge, then the bottom-left corner.
            lineTo(START * r, h)
            cubicTo(1.08849f * r, h, 0.86840f * r, h, 0.63149f * r, h - 0.07491f * r)
            cubicTo(0.37282f * r, h - 0.16935f * r, 0.16935f * r, h - 0.37282f * r, 0.07491f * r, h - 0.63149f * r)
            cubicTo(0f, h - 0.86840f * r, 0f, h - 1.08849f * r, 0f, h - START * r)
            // Left edge, then the top-left corner.
            lineTo(0f, START * r)
            cubicTo(0f, 1.08849f * r, 0f, 0.86840f * r, 0.07491f * r, 0.63149f * r)
            cubicTo(0.16935f * r, 0.37282f * r, 0.37282f * r, 0.16935f * r, 0.63149f * r, 0.07491f * r)
            cubicTo(0.86840f * r, 0f, 1.08849f * r, 0f, START * r, 0f)
            close()
        }
    }
}
