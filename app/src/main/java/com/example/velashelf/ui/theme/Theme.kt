package com.example.velashelf.ui.theme

import androidx.compose.runtime.Composable
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/** VelaShelf is always dark, like tvOS. */
@Composable
fun VelaShelfTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = TextPrimary,
            onPrimary = Ink,
            secondary = Accent,
            background = Ink,
            onBackground = TextPrimary,
            surface = InkRaised,
            onSurface = TextPrimary,
            surfaceVariant = GlassFill,
            onSurfaceVariant = TextSecondary,
            inverseSurface = TextPrimary,
            inverseOnSurface = Ink,
        ),
        typography = Typography,
        content = content,
    )
}
