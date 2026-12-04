package com.example.velashelf.ui.settings

import com.example.velashelf.ui.theme.Accent
import com.example.velashelf.ui.home.tileBorder
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.components.TileShape
import com.example.velashelf.ui.components.LocalFocusTint
import androidx.tv.material3.Surface
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Icon
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.ui.components.ChoiceDialog
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.SectionHeader
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary

/**
 * A settings page: title, optional intro, then [content] in a scrolling column. The first item
 * given [first] gets focus when the page opens.
 */
@Composable
internal fun SettingsPage(
    title: String,
    intro: String? = null,
    content: @Composable ColumnScope.(first: FocusRequester) -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusSafely() }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 64.dp, vertical = 36.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        SettingsHeader(title, intro)
        content(first)
        Spacer(Modifier.height(24.dp))
    }
}


/** A Settings area's colour and icon, the same as its tile on the Settings page. */
class SettingsAccent(val tint: androidx.compose.ui.graphics.Color, val icon: androidx.compose.ui.graphics.vector.ImageVector)

/** The accent of the Settings page being shown; null outside Settings. */
val LocalSettingsAccent = androidx.compose.runtime.compositionLocalOf<SettingsAccent?> { null }

/** A Settings page's title, with its area's coloured icon (as on its tile) and an intro below. */
@Composable
internal fun SettingsHeader(title: String, intro: String? = null, modifier: Modifier = Modifier) {
    val accent = LocalSettingsAccent.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (accent != null) {
            androidx.compose.foundation.layout.Box(
                Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape).background(accent.tint.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) { androidx.tv.material3.Icon(accent.icon, contentDescription = null, tint = accent.tint, modifier = Modifier.size(28.dp)) }
            Spacer(Modifier.width(18.dp))
        }
        Column {
            Text(title, style = MaterialTheme.typography.headlineLarge, color = TextPrimary)
            if (intro != null) Text(intro, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
    }
}

/** A titled glass card holding rows. */
@Composable
internal fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        SectionHeader(title)
        GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
        }
    }
}

/** On / off row. */
@Composable
internal fun ToggleRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    GlassRow(
        title = title,
        subtitle = subtitle,
        onClick = { onChange(!checked) },
        trailing = { SettingSwitch(checked) },
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
    )
}

/** Shows the current choice; OK opens a list to pick another. */
@Composable
internal fun <T> OptionRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onPick: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    describe: (T) -> String? = { null },
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    // The choice shows on the right as a value; underneath, what that choice does.
    GlassRow(
        title = title,
        subtitle = describe(selected),
        icon = icon,
        trailing = { ValuePill(label(selected)) },
        onClick = { open = true },
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
    )
    if (open) {
        ChoiceDialog(
            title = title,
            options = options,
            label = label,
            subtitle = describe,
            selected = selected,
            onDismiss = { open = false },
            onPick = {
                open = false
                onPick(it)
            },
        )
    }
}

/** A row that does something when pressed. */
@Composable
internal fun ActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    GlassRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onClick = onClick,
        destructive = destructive,
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
    )
}

/** An on/off switch, in the page's colour when on. */
@Composable
internal fun SettingSwitch(on: Boolean) {
    val content = LocalContentColor.current
    val tint = LocalFocusTint.current ?: Accent
    val knob by animateDpAsState(if (on) 20.dp else 0.dp, label = "switchKnob")
    Box(
        Modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(RoundedCornerShape(50))
            .background(if (on) tint else content.copy(alpha = 0.18f))
            .padding(3.dp),
    ) {
        Box(Modifier.offset(x = knob).size(22.dp).clip(CircleShape).background(Color.White))
    }
}

/** The current choice of an option, shown as a soft pill with an arrow: press OK to change it. */
@Composable
internal fun ValuePill(value: String) {
    val tint = LocalFocusTint.current ?: Accent
    Row(
        Modifier
            .widthIn(max = 380.dp)
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = 0.2f))
            .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(value, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

/**
 * A large card for a page's main actions (preview, browse, your photos), in the page's colour:
 * the things you came to do, set apart from the settings below.
 */
@Composable
internal fun ShortcutCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = LocalFocusTint.current ?: Accent
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier.height(112.dp),
        shape = ClickableSurfaceDefaults.shape(TileShape),
        scale = TvFocus.scale(1.05f),
        border = tileBorder(),
        glow = TvFocus.glow(22.dp, tint.copy(alpha = 0.55f)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = tint.copy(alpha = 0.12f),
            focusedContainerColor = lerp(Color(0xFF1B1F2A), tint, 0.32f),
            contentColor = TextPrimary,
            focusedContentColor = Color.White,
        ),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (focused) Color.White.copy(alpha = 0.2f) else tint.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, contentDescription = null, tint = if (focused) Color.White else tint, modifier = Modifier.size(26.dp)) }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (focused) Color.White.copy(alpha = 0.82f) else TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
