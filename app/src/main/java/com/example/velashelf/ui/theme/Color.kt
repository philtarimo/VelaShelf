package com.example.velashelf.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** One full set of UI colours. */
@Immutable
class Palette(
    val ink: Color,
    val inkRaised: Color,
    val glassFill: Color,
    val glassFillFocused: Color,
    val glassStroke: Color,
    val glassPanel: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val focusGlow: Color,
    /** Background of a focused row or button, and the content drawn on it. */
    val focusSurface: Color,
    val onFocusSurface: Color,
    /** Darkens (Night) or lightens (Daylight) art so text on top stays legible. */
    val scrim: Color,
    val isLight: Boolean,
)

val NightPalette = Palette(
    ink = Color(0xFF07080B),
    inkRaised = Color(0xFF14161C),
    glassFill = Color(0x1AFFFFFF),
    glassFillFocused = Color(0x33FFFFFF),
    glassStroke = Color(0x29FFFFFF),
    glassPanel = Color(0xCC101318),
    textPrimary = Color(0xFFF5F6F8),
    textSecondary = Color(0xB3F5F6F8),
    textTertiary = Color(0x73F5F6F8),
    focusGlow = Color(0x66FFFFFF),
    focusSurface = Color.White,
    onFocusSurface = Color(0xFF07080B),
    scrim = Color.Black,
    isLight = false,
)

val DaylightPalette = Palette(
    ink = Color(0xFFEDEFF3),
    inkRaised = Color(0xFFFFFFFF),
    glassFill = Color(0x8CFFFFFF),
    glassFillFocused = Color(0xD9FFFFFF),
    glassStroke = Color(0x24000000),
    glassPanel = Color(0xE6F8F9FB),
    textPrimary = Color(0xFF14161B),
    textSecondary = Color(0xB314161B),
    textTertiary = Color(0x7314161B),
    focusGlow = Color(0x4D000000),
    focusSurface = Color(0xFF14161B),
    onFocusSurface = Color.White,
    scrim = Color.White,
    isLight = true,
)

/**
 * The live theme. MainActivity sets it from the viewer's look; every colour below reads it, so
 * anything drawn with them follows a change of palette or accent at once (reads are snapshot state).
 */
object ThemeState {
    var palette: Palette by mutableStateOf(NightPalette)

    /** Colour taken from the wallpaper, or null when wallpaper matching is off. */
    var accent: Color? by mutableStateOf(null)
}

private val palette get() = ThemeState.palette

val Ink: Color get() = palette.ink
val InkRaised: Color get() = palette.inkRaised
val GlassFill: Color get() = palette.glassFill
val GlassFillFocused: Color get() = palette.glassFillFocused
val GlassStroke: Color get() = palette.glassStroke
val TextPrimary: Color get() = palette.textPrimary
val TextSecondary: Color get() = palette.textSecondary
val TextTertiary: Color get() = palette.textTertiary
val FocusSurface: Color get() = palette.focusSurface
val OnFocusSurface: Color get() = palette.onFocusSurface
val Scrim: Color get() = palette.scrim

/** Panels pick up a breath of the wallpaper's colour when matching is on. */
val GlassPanel: Color
    get() {
        val accent = ThemeState.accent ?: return palette.glassPanel
        return lerp(palette.glassPanel, accent.copy(alpha = palette.glassPanel.alpha), 0.14f)
    }

/** Glow under focused items: the wallpaper's colour when matching, otherwise soft white / black. */
val FocusGlow: Color get() = ThemeState.accent?.copy(alpha = 0.55f) ?: palette.focusGlow

/** Highlight colour for checks, headers and the favorites tray edge. */
val Accent: Color get() = ThemeState.accent ?: if (palette.isLight) Color(0xFF0A64D6) else Color(0xFF6EA8FF)

val LiveRed = Color(0xFFFF3B30)

val LiveTvTileBrush = Brush.linearGradient(listOf(Color(0xFFFF5A36), Color(0xFFE0245E), Color(0xFF7B1FA2)))
