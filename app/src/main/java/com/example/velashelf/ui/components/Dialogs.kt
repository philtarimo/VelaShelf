package com.example.velashelf.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.foundation.background
import com.example.velashelf.data.AppearancePrefs
import com.example.velashelf.data.IconShape
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary

/** The active viewer's look, for components deep in the tree (tiles, icons). */
val LocalLook = compositionLocalOf { AppearancePrefs() }

/** Changes whenever artwork should be reloaded (icon pack or custom art changed). */
val LocalArtEpoch = compositionLocalOf { 0 }

/** Outline for app icons. */
fun IconShape.toShape(): Shape = when (this) {
    IconShape.ROUNDED -> RoundedCornerShape(22)
    IconShape.CIRCLE -> CircleShape
    IconShape.SOFT -> RoundedCornerShape(34)
    IconShape.SQUARE -> RoundedCornerShape(8)
    IconShape.LEAF -> RoundedCornerShape(topStartPercent = 50, topEndPercent = 12, bottomEndPercent = 50, bottomStartPercent = 12)
}


/** A centred glass dialog with a title and optional message. */
@Composable
fun GlassDialog(
    title: String,
    onDismiss: () -> Unit,
    message: String? = null,
    width: Int = 560,
    // For ones with a text box: pinned to the top, since TV keyboards rise from the bottom and
    // would cover a centred box.
    top: Boolean = false,
    content: @Composable () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val card = @Composable {
            GlassCard(Modifier.width(width.dp), padding = PaddingValues(28.dp)) {
                Text(title, style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                if (message != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(message, style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
                }
                Spacer(Modifier.height(20.dp))
                content()
            }
        }
        if (top) {
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxSize().padding(top = 40.dp),
                contentAlignment = androidx.compose.ui.Alignment.TopCenter,
            ) { card() }
        } else {
            card()
        }
    }
}

/** Plain message with an OK button. */
@Composable
fun NoticeDialog(title: String, message: String, onDismiss: () -> Unit) {
    val ok = remember { FocusRequester() }
    LaunchedEffect(Unit) { ok.requestFocusSafely() }
    GlassDialog(title, onDismiss, message) {
        GlassButton("OK", onClick = onDismiss, modifier = Modifier.focusRequester(ok))
    }
}

/**
 * Four-digit PIN pad. Works with the on-screen keys or the remote's number buttons.
 * [onSubmit] returns false to reject the PIN (the dots shake back to empty).
 */
@Composable
fun PinDialog(title: String, message: String?, onDismiss: () -> Unit, onSubmit: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusSafely() }

    fun type(digit: Char) {
        if (pin.length >= 4) return
        pin += digit
        wrong = false
        if (pin.length == 4) {
            if (!onSubmit(pin)) {
                wrong = true
                pin = ""
            }
        }
    }

    GlassDialog(title, onDismiss, if (wrong) "That PIN isn't right. Try again." else message, width = 460) {
        Column(
            Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
                val code = event.nativeKeyEvent.keyCode
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (code) {
                    in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 -> {
                        type('0' + (code - android.view.KeyEvent.KEYCODE_0)); true
                    }
                    in android.view.KeyEvent.KEYCODE_NUMPAD_0..android.view.KeyEvent.KEYCODE_NUMPAD_9 -> {
                        type('0' + (code - android.view.KeyEvent.KEYCODE_NUMPAD_0)); true
                    }
                    android.view.KeyEvent.KEYCODE_DEL -> { pin = pin.dropLast(1); true }
                    else -> false
                }
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(4) { i ->
                    Box(
                        Modifier.size(18.dp).clip(CircleShape)
                            .background(if (i < pin.length) TextPrimary else TextTertiary.copy(alpha = 0.3f)),
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            val keys = listOf("123", "456", "789", "⌫0")
            keys.forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    row.forEachIndexed { c, key ->
                        GlassButton(
                            key.toString(),
                            onClick = { if (key == '⌫') pin = pin.dropLast(1) else type(key) },
                            modifier = Modifier.width(96.dp).then(if (r == 0 && c == 0) Modifier.focusRequester(first) else Modifier),
                        )
                    }
                }
            }
        }
    }
}

/** One-line text entry with Save / Cancel. */
@Composable
fun TextEntryDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    placeholder: String = "",
    message: String? = null,
) {
    var text by remember { mutableStateOf(initial) }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocusSafely() }
    GlassDialog(title, onDismiss, message, top = true) {
        TvTextField(
            value = text,
            onValueChange = { text = it.take(80) },
            placeholder = placeholder,
            focusRequester = field,
            onDone = { onSave(text) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton("Save", onClick = { onSave(text) })
            GlassButton("Cancel", onClick = onDismiss)
        }
    }
}

/** A list of choices; [selected] gets a check mark. */
@Composable
fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    label: (T) -> String,
    onDismiss: () -> Unit,
    onPick: (T) -> Unit,
    selected: T? = null,
    subtitle: (T) -> String? = { null },
    message: String? = null,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusSafely() }
    GlassDialog(title, onDismiss, message) {
        LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(options) { i, option ->
                val isSelected = option == selected
                GlassRow(
                    title = label(option),
                    subtitle = subtitle(option),
                    onClick = { onPick(option) },
                    trailing = if (isSelected) ({ Text("✓", style = MaterialTheme.typography.titleMedium) }) else null,
                    modifier = Modifier.fillMaxWidth()
                        .then(if (((selected == null || selected !in options) && i == 0) || isSelected) Modifier.focusRequester(first) else Modifier),
                )
            }
        }
    }
}
