package com.example.velashelf.ui.settings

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
        trailing = { CheckMark(checked) },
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
    GlassRow(
        title = title,
        subtitle = label(selected),
        icon = icon,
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
