package com.example.velashelf.ui.components

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.tv.material3.LocalContentColor
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.ui.theme.FocusSurface
import com.example.velashelf.ui.theme.OnFocusSurface
import com.example.velashelf.ui.theme.FocusGlow
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.GlassFillFocused
import com.example.velashelf.ui.theme.GlassPanel
import com.example.velashelf.ui.theme.GlassStroke
import com.example.velashelf.ui.theme.Ink
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary

/**
 * Every box. Continuous corners (see [SmoothCornerShape]) where Android can cut a box to any
 * shape itself, from Android 13. Before that, a custom shape is cut by a slower route that some
 * TV graphics chips get wrong once the box is scaled up for focus, leaving the selected box
 * square; plain rounded corners are always cut natively, so older TVs get those.
 */
val TileShape: androidx.compose.ui.graphics.Shape =
    if (android.os.Build.VERSION.SDK_INT >= 33) SmoothCornerShape(16.dp) else RoundedCornerShape(16.dp)

/** Shared tvOS focus treatment: 1.08x scale, soft white glow, hairline white border. */
object TvFocus {
    @Composable
    fun scale(focused: Float = 1.08f) = ClickableSurfaceDefaults.scale(focusedScale = focused, pressedScale = 0.98f)

    @Composable
    fun border(shape: androidx.compose.ui.graphics.Shape = TileShape) = ClickableSurfaceDefaults.border(
        border = Border(BorderStroke(1.dp, GlassStroke), shape = shape),
        focusedBorder = Border(focusStroke(), shape = shape),
    )

    @Composable
    fun glow(elevation: Dp = 20.dp, color: Color = FocusGlow) = ClickableSurfaceDefaults.glow(
        focusedGlow = Glow(elevationColor = color, elevation = elevation),
    )
}

/** Translucent dark glass container. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(28.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .background(GlassPanel, RoundedCornerShape(24.dp))
            .border(1.dp, GlassStroke, RoundedCornerShape(24.dp))
            .padding(padding),
        content = content,
    )
}

/** A pill-shaped glass button with tvOS focus behaviour (inverts to white when focused, or takes a Settings page's colour). */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(50)
    // On a Settings page, the page's own colour (as for its rows); elsewhere white.
    val tint = LocalFocusTint.current
    val (interaction, mirror) = rememberFocusMirror()
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.then(mirror),
        interactionSource = interaction,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = TvFocus.scale(1.05f),
        glow = if (tint != null) TvFocus.glow(16.dp, tint.copy(alpha = 0.45f)) else TvFocus.glow(12.dp),
        border = if (Access.boldFocus) ClickableSurfaceDefaults.border(focusedBorder = Border(focusStroke(), shape = shape)) else ClickableSurfaceDefaults.border(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = GlassFill,
            contentColor = TextPrimary,
            focusedContainerColor = if (tint != null) androidx.compose.ui.graphics.lerp(Color(0xFF1B1F2A), tint, 0.45f) else FocusSurface,
            focusedContentColor = if (tint != null) Color.White else OnFocusSurface,
            disabledContainerColor = GlassFill.copy(alpha = 0.05f),
            disabledContentColor = TextTertiary,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * An interaction source for a TV Surface, plus a modifier that keeps its focus look honest.
 *
 * A Surface draws "focused" from focus events it only starts listening for once it's on screen.
 * When Compose hands focus to a control the moment it appears (as on a page with a single
 * button, after the focused control of the page before goes away), that event comes too early:
 * the control has focus, OK works, but it's drawn as if it weren't. The modifier sees the real
 * focus and, if the Surface missed it, tells it again a moment later.
 */
@Composable
fun rememberFocusMirror(): Pair<MutableInteractionSource, Modifier> {
    val interaction = remember { MutableInteractionSource() }
    val drawnFocused by interaction.collectIsFocusedAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val mine = remember { arrayOfNulls<androidx.compose.foundation.interaction.FocusInteraction.Focus>(1) }
    val focusedNow = remember { BooleanArray(1) }
    val modifier = Modifier.onFocusChanged { state ->
        focusedNow[0] = state.isFocused
        val ours = mine[0]
        if (state.isFocused && ours == null) {
            scope.launch {
                kotlinx.coroutines.delay(32) // after the Surface has started listening
                if (focusedNow[0] && !drawnFocused && mine[0] == null) {
                    val focus = androidx.compose.foundation.interaction.FocusInteraction.Focus()
                    mine[0] = focus
                    interaction.emit(focus)
                }
            }
        } else if (!state.isFocused && ours != null) {
            mine[0] = null
            scope.launch { interaction.emit(androidx.compose.foundation.interaction.FocusInteraction.Unfocus(ours)) }
        }
    }
    return interaction to modifier
}

/** A full-width glass list row used by menus and settings. */
@Composable
fun GlassRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    val shape = RoundedCornerShape(14.dp)
    // On a Settings page the highlight is a deep wash of that page's own colour with white text,
    // like its tile; elsewhere (menus, dialogs) it stays the plain highlight.
    val tint = LocalFocusTint.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = TvFocus.scale(1.03f),
        glow = if (tint != null) TvFocus.glow(16.dp, tint.copy(alpha = 0.45f)) else TvFocus.glow(10.dp),
        border = if (Access.boldFocus) ClickableSurfaceDefaults.border(focusedBorder = Border(focusStroke(), shape = shape)) else ClickableSurfaceDefaults.border(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = if (destructive) Color(0xFFFF6B61) else TextPrimary,
            focusedContainerColor = if (tint != null) androidx.compose.ui.graphics.lerp(Color(0xFF1B1F2A), tint, 0.3f) else FocusSurface,
            focusedContentColor = when {
                destructive -> if (tint != null) Color(0xFFFF8A80) else Color(0xFFD70015)
                tint != null -> Color.White
                else -> Ink
            },
            disabledContainerColor = Color.Transparent,
            disabledContentColor = TextTertiary,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                leading != null -> { leading(); Spacer(Modifier.width(16.dp)) }
                // On a Settings page the icon sits in a badge of the page's colour.
                icon != null && tint != null && !destructive -> {
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(if (focused) Color.White.copy(alpha = 0.2f) else tint.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(icon, contentDescription = null, tint = if (focused || !enabled) LocalContentColor.current else tint, modifier = Modifier.size(22.dp)) }
                    Spacer(Modifier.width(16.dp))
                }
                icon != null -> {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(16.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = androidx.tv.material3.LocalContentColor.current.copy(alpha = 0.7f),
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(16.dp))
                trailing()
            }
        }
    }
}


/** The colour of the Settings page being shown, for its rows' highlight; null outside Settings. */
val LocalFocusTint = androidx.compose.runtime.compositionLocalOf<Color?> { null }

/** D-pad friendly single-line text field (BasicTextField wrapped in glass). */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    focusRequester: FocusRequester? = null,
    onDone: () -> Unit = {},
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    val focusManager = LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    // Leaving the field (Up / Down, or a page that moves on) takes the keyboard with it, so it
    // never stays over the buttons below.
    val wasFocused = remember { BooleanArray(1) }
    androidx.compose.runtime.LaunchedEffect(focused) {
        if (wasFocused[0] && !focused) keyboard?.hide()
        wasFocused[0] = focused
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        interactionSource = interaction,
        textStyle = TextStyle(color = TextPrimary, fontSize = 18.sp),
        cursorBrush = SolidColor(TextPrimary),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
        // The keyboard's tick always closes it, whatever the screen does next.
        keyboardActions = KeyboardActions(onDone = {
            keyboard?.hide()
            onDone()
        }),
        modifier = modifier
            // A single-line field has no use for Up / Down, so they always move focus off it;
            // otherwise some remotes leave the user stuck in the field.
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
                    Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                    else -> false
                }
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .background(if (focused) GlassFillFocused else GlassFill, shape)
            .border(if (focused) focusStroke() else BorderStroke(1.dp, GlassStroke), shape)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(placeholder, color = TextTertiary, fontSize = 18.sp)
                inner()
            }
        },
    )
}

/**
 * A text box for forms. The D-pad moves over it like any button, without the keyboard popping up
 * and trapping the remote; OK opens a typing panel at the top of the screen, clear of the keyboard,
 * so what's typed stays in view. The keyboard's tick, Done or Back closes the panel.
 */
@Composable
fun TvEntryField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    /** A Phone button beside the box, to type into it from a phone. Off for short ones, like a name. */
    showPhone: Boolean = true,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val box = remember { FocusRequester() }
    val shape = RoundedCornerShape(12.dp)
    val tint = LocalFocusTint.current
    val wasEditing = remember { BooleanArray(1) }
    LaunchedEffect(editing) {
        if (wasEditing[0] && !editing) box.requestFocusSafely()
        wasEditing[0] = editing
    }

    // Typing from a phone: a button beside the box, not in the typing panel, because a TV's
    // keyboard takes the remote as soon as it opens and nothing past it can be reached. The page
    // is served only once asked for, until its code is closed.
    var phone by remember { mutableStateOf<com.example.velashelf.phone.PhoneKeyboard?>(null) }
    val latest by androidx.compose.runtime.rememberUpdatedState(value)
    val change by androidx.compose.runtime.rememberUpdatedState(onValueChange)
    androidx.compose.runtime.DisposableEffect(phone) {
        val running = phone
        onDispose { running?.stop() }
    }

    // The caller's modifier (width, weight, focus requester) is the row's: a focus requester on
    // it lands on the box, the row's first focusable part.
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Surface(
            onClick = { editing = true },
            modifier = Modifier.weight(1f).focusRequester(box),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = TvFocus.scale(1f),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, GlassStroke), shape = shape),
                focusedBorder = Border(focusStroke(), shape = shape),
            ),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = GlassFill,
                contentColor = TextPrimary,
                focusedContainerColor = tint?.copy(alpha = 0.35f) ?: GlassFillFocused,
                focusedContentColor = TextPrimary,
            ),
        ) {
            Text(
                value.ifEmpty { placeholder },
                color = if (value.isEmpty()) TextTertiary else TextPrimary,
                fontSize = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            )
        }
        if (showPhone) Spacer(Modifier.width(12.dp))
        if (showPhone) GlassButton(
            "Phone",
            icon = ExtraIcons.Phone,
            onClick = {
                val isAddress = keyboardType == KeyboardType.Uri
                phone = com.example.velashelf.phone.PhoneKeyboard(
                    current = { latest },
                    title = label,
                    hint = "What you type or paste here goes into the box on your TV straight away.",
                    placeholder = placeholder,
                    maxChars = if (isAddress) 2048 else 200,
                    inputType = if (isAddress) "url" else "text",
                ).also { it.start() }
            },
        )
    }

    phone?.let { keyboard ->
        val typed by keyboard.text.collectAsState()
        val connected by keyboard.connected.collectAsState()
        LaunchedEffect(typed) { typed?.let { change(it) } }
        // Stays open while the phone types, showing what's arrived; Done closes it, and the
        // phone's page with it.
        val shown = typed
        PhoneLinkDialog(
            title = "Type from Your Phone",
            steps = "1. Scan the code with your phone's camera.\n2. Type or paste on the phone.\n3. Press Done here when it's in.",
            address = keyboard.address,
            status = when {
                shown != null -> "On the TV: " + if (shown.length > 80) shown.take(80) + "…" else shown
                connected -> "Phone connected. Start typing."
                else -> "Waiting for your phone… It must be on the same Wi-Fi as the TV."
            },
            done = connected,
            onClose = { phone = null },
        )
    }

    if (editing) {
        val field = remember { FocusRequester() }
        LaunchedEffect(Unit) { field.requestFocusSafely() }

        Dialog(
            onDismissRequest = { editing = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            // Pinned to the top: TV keyboards rise from the bottom and would cover a centred box.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                GlassCard(Modifier.padding(top = 40.dp).width(880.dp), padding = PaddingValues(24.dp)) {
                    Text(label, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    Spacer(Modifier.size(12.dp))
                    TvTextField(
                        value = value,
                        onValueChange = onValueChange,
                        placeholder = placeholder,
                        keyboardType = keyboardType,
                        focusRequester = field,
                        onDone = { editing = false },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.size(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlassButton("Done", onClick = { editing = false })
                        Spacer(Modifier.width(16.dp))
                        Text(
                            "Press ✓ on the keyboard when you've finished. Long addresses are easier with Phone, beside the box.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }
    }
}


@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier.padding(start = 4.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        color = TextSecondary,
        letterSpacing = 1.5.sp,
    )
}
