package ui.components.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import ui.theme.*
import java.awt.Toolkit
import java.awt.event.KeyEvent as AwtKeyEvent

/**
 * Labelled text field: visible label above, optional leading icon, inline error or helper text below.
 * Password fields get a reveal toggle and a Caps Lock warning. Enter calls [onSubmit].
 */
@Composable
fun SvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    leadingIcon: ImageVector? = null,
    isPassword: Boolean = false,
    error: String? = null,
    helper: String? = null,
    required: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    monospace: Boolean = false,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    trailing: (@Composable () -> Unit)? = null,
    onSubmit: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var revealed by remember { mutableStateOf(false) }
    var capsLock by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        when {
            error != null -> SvColors.danger
            focused -> SvColors.accent.copy(alpha = 0.8f)
            else -> SvColors.border
        },
        tween(SvMotion.fast)
    )

    fun refreshCapsLock() {
        if (isPassword) capsLock = runCatching {
            Toolkit.getDefaultToolkit().getLockingKeyState(AwtKeyEvent.VK_CAPS_LOCK)
        }.getOrDefault(false)
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(SvSpace.xs + 2.dp)) {
        Text(
            text = if (required) "$label *" else label,
            style = SvType.label.copy(color = if (error != null) SvColors.danger else SvColors.textSecondary)
        )

        Row(
            modifier = Modifier
                .svShake(error)
                .fillMaxWidth()
                .heightIn(min = 42.dp)
                .clip(SvShapes.md)
                .background(if (enabled) SvColors.elevated else SvColors.card)
                .border(if (focused) 1.5.dp else 1.dp, borderColor, SvShapes.md)
                .padding(horizontal = SvSpace.md),
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top
        ) {
            if (leadingIcon != null) {
                Icon(
                    leadingIcon, contentDescription = null,
                    tint = if (focused) SvColors.accent else SvColors.textMuted,
                    modifier = Modifier.padding(top = if (singleLine) 0.dp else SvSpace.md).size(18.dp)
                )
                Spacer(Modifier.width(SvSpace.sm + 2.dp))
            }

            Box(
                modifier = Modifier.weight(1f).padding(vertical = SvSpace.md),
                contentAlignment = Alignment.CenterStart
            ) {
                val state = rememberSyncedTextFieldState(value) {
                    onValueChange(it)
                    refreshCapsLock()
                }
                if (state.text.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = SvType.body.copy(color = SvColors.textDisabled))
                }
                val textStyle = (if (monospace || (isPassword && revealed)) SvType.mono else SvType.body)
                    .copy(color = SvColors.textPrimary)
                val fieldModifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged { if (it.isFocused) refreshCapsLock() }
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyUp) refreshCapsLock()
                        if (onSubmit != null && (singleLine || isPassword) && event.type == KeyEventType.KeyDown &&
                            (event.key == Key.Enter || event.key == Key.NumPadEnter)
                        ) {
                            onSubmit(); true
                        } else false
                    }
                CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                    if (isPassword) {
                        // Secure field: masked without showing the last typed character, and copy/cut disabled.
                        BasicSecureTextField(
                            state = state,
                            enabled = enabled,
                            textObfuscationMode = if (revealed) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                            interactionSource = interaction,
                            cursorBrush = SolidColor(SvColors.accent),
                            textStyle = textStyle,
                            modifier = fieldModifier
                        )
                    } else {
                        BasicTextField(
                            state = state,
                            enabled = enabled,
                            lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minHeightInLines = minLines),
                            interactionSource = interaction,
                            cursorBrush = SolidColor(SvColors.accent),
                            textStyle = textStyle,
                            modifier = fieldModifier
                        )
                    }
                }
            }

            if (isPassword) {
                SvIconButton(
                    icon = if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    label = if (revealed) "Hide" else "Show",
                    onClick = { revealed = !revealed },
                    size = 30
                )
            }
            trailing?.invoke()
        }

        val message = error ?: if (isPassword && capsLock && focused) "Caps Lock is on" else helper
        // Keyed on the text, so a new error or the Caps Lock warning slides in each time it changes.
        if (message != null) key(message) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SvSpace.xs),
                modifier = Modifier.svEnter(offset = 6.dp)
            ) {
                if (error != null) Icon(Icons.Default.ErrorOutline, null, tint = SvColors.danger, modifier = Modifier.size(14.dp))
                Text(
                    message,
                    style = SvType.caption.copy(
                        color = when {
                            error != null -> SvColors.danger
                            capsLock && isPassword && focused -> SvColors.warning
                            else -> SvColors.textMuted
                        }
                    )
                )
            }
        }
    }
}

/**
 * A [TextFieldState] kept in step with a plain [value]/[onValueChange] pair, so callers can keep holding the text
 * themselves. What the user types is reported through [onValueChange]; when the caller's [value] then differs from
 * what was last reported (it cleared, filtered, rejected or replaced the text), the field shows the caller's value.
 */
@Composable
internal fun rememberSyncedTextFieldState(value: String, onValueChange: (String) -> Unit): TextFieldState {
    val state = remember { TextFieldState(value) }
    val onChange by rememberUpdatedState(onValueChange)
    val lastReported = remember { mutableStateOf(value) }
    var reports by remember { mutableIntStateOf(0) }

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != lastReported.value) {
                lastReported.value = text
                onChange(text)
                reports++
            }
        }
    }
    // Re-checked after every report too, so a change the caller turned down is undone.
    LaunchedEffect(value, reports) {
        if (value != lastReported.value) {
            lastReported.value = value
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    return state
}

/**
 * Search box with icon, clear button and Esc to clear.
 */
@Composable
fun SvSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()

    Row(
        modifier = modifier
            .height(46.dp)
            .clip(SvShapes.md)
            .background(Color(0x59000000))
            .border(1.dp, if (focused) SvColors.accent.copy(alpha = 0.7f) else Color.Transparent, SvShapes.md)
            .padding(start = SvSpace.lg, end = SvSpace.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            val state = rememberSyncedTextFieldState(value, onValueChange)
            if (state.text.isEmpty()) Text(placeholder, style = SvType.body.copy(color = SvColors.textMuted))
            CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                BasicTextField(
                    state = state,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    interactionSource = interaction,
                    cursorBrush = SolidColor(SvColors.accent),
                    textStyle = SvType.body.copy(color = SvColors.textPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape && value.isNotEmpty()) {
                                onValueChange(""); true
                            } else false
                        }
                )
            }
        }
        if (value.isNotEmpty()) {
            SvIconButton(Icons.Default.Close, "Clear search (Esc)", onClick = { onValueChange("") }, size = 30)
        } else {
            SvTooltip("Search (Ctrl+F)") {
                Icon(Icons.Default.Search, null, tint = SvColors.textSecondary, modifier = Modifier.padding(end = SvSpace.xs).size(22.dp))
            }
        }
    }
}

/**
 * Labelled dropdown with the same look as [SvTextField].
 */
@Composable
fun <T> SvDropdown(
    label: String,
    items: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    itemLabel: (T) -> String,
    modifier: Modifier = Modifier,
    placeholder: String = "Select…",
    leadingIcon: ImageVector? = null,
    error: String? = null,
    required: Boolean = false,
) {
    var expanded by remember { mutableStateOf(false) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(SvSpace.xs + 2.dp)) {
        Text(
            if (required) "$label *" else label,
            style = SvType.label.copy(color = if (error != null) SvColors.danger else SvColors.textSecondary)
        )
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(SvShapes.md)
                    .background(SvColors.elevated)
                    .border(1.dp, if (error != null) SvColors.danger else if (expanded) SvColors.accent else SvColors.border, SvShapes.md)
                    .clickable { expanded = true }
                    .pointerHoverIcon(PointerIcon.Hand)
                    .padding(horizontal = SvSpace.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leadingIcon != null) {
                    Icon(leadingIcon, null, tint = SvColors.textMuted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(SvSpace.sm + 2.dp))
                }
                Text(
                    selected?.let(itemLabel) ?: placeholder,
                    style = SvType.body.copy(color = if (selected != null) SvColors.textPrimary else SvColors.textDisabled),
                    modifier = Modifier.weight(1f)
                )
                Icon(Icons.Default.ExpandMore, null, tint = SvColors.textMuted)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.background(SvColors.surfaceSolid)
            ) {
                items.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(itemLabel(item), style = SvType.body.copy(color = SvColors.textPrimary)) },
                        trailingIcon = if (item == selected) {
                            { Icon(Icons.Default.Check, null, tint = SvColors.accent, modifier = Modifier.size(18.dp)) }
                        } else null,
                        onClick = {
                            onSelect(item)
                            expanded = false
                        }
                    )
                }
            }
        }
        error?.let { Text(it, style = SvType.caption.copy(color = SvColors.danger)) }
    }
}

/**
 * Toggleable pill, used for categories and filters.
 */
@Composable
fun SvChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val background by animateColorAsState(if (selected) SvColors.hover else Color.Transparent, tween(SvMotion.fast))
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .svPress(interaction, pressed = 0.93f)
            .height(30.dp)
            .clip(SvShapes.pill)
            .background(background)
            .border(1.dp, if (selected) SvColors.borderStrong else SvColors.border, SvShapes.pill)
            .clickable(interaction, indication = null, onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = SvSpace.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SvSpace.xs + 2.dp)
    ) {
        val color = if (selected) SvColors.textPrimary else SvColors.textSecondary
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
        else if (selected) Icon(Icons.Default.Check, null, tint = color, modifier = Modifier.size(14.dp))
        Text(text, style = SvType.caption.copy(color = color))
    }
}

/**
 * Accent-coloured slider. [steps] is the number of stops between the ends, as in Material's slider.
 */
@Composable
fun SvSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val state = remember(valueRange, steps) { SliderState(value, steps, valueRange) }
    // Follow the caller's value when it changes from elsewhere (a reset, or a value it adjusted).
    SideEffect { if (state.value != value) state.value = value }
    Slider(
        state = state,
        onValueChange = {
            state.value = it
            onValueChange(it)
        },
        onValueChangeFinished = onValueChangeFinished,
        modifier = modifier,
        colors = SliderDefaults.colors(
            thumbColor = SvColors.accent,
            activeTrackColor = SvColors.accent,
            inactiveTrackColor = SvColors.elevated
        )
    )
}
