package com.example.velashelf.ui.components

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp

/**
 * Lets a child draw [amount] beyond its parent's horizontal padding on both sides (full-bleed hero,
 * or a row whose focused/scaled tiles shouldn't be clipped at the edge).
 */
fun Modifier.bleedHorizontal(amount: Dp): Modifier = layout { measurable, constraints ->
    val extra = amount.roundToPx()
    val width = constraints.maxWidth + extra * 2
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
}

/** FocusRequester.requestFocus throws if the target isn't composed yet; retry for a few frames. */
suspend fun FocusRequester.requestFocusSafely(attempts: Int = 10): Boolean {
    repeat(attempts) {
        try {
            requestFocus()
            return true
        } catch (_: IllegalStateException) {
            withFrameNanos { }
        }
    }
    return false
}
