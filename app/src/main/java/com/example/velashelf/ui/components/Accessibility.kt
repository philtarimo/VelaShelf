package com.example.velashelf.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.unit.dp
import com.example.velashelf.ui.theme.FocusSurface

/**
 * The accessibility choices under Appearance that reach every screen:
 *  - Bold Focus: a thick, solid outline on whatever is selected;
 *  - Reduce Motion: no zooms, slides or fades ([ReducedMotion]);
 *  - Larger Text: applied where the screen is set up, as a bigger font scale.
 */
object Access {
    var boldFocus by mutableStateOf(false)
}

/** The outline on a selected box or field. */
fun focusStroke(): BorderStroke =
    if (Access.boldFocus) BorderStroke(4.dp, FocusSurface) else BorderStroke(2.dp, FocusSurface.copy(alpha = 0.9f))

/**
 * Every Compose animation in the main window reads its speed from this: 1 normally, 0 with Reduce
 * Motion, which makes each one jump straight to where it ends.
 */
object ReducedMotion : MotionDurationScale {
    @Volatile var on = false
    override val scaleFactor: Float get() = if (on) 0f else 1f
}
