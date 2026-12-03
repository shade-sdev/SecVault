package ui.components.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = SvType.body.copy(color = SvColors.textDisabled))
                }
                CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                    BasicTextField(
                        value = value,
                        onValueChange = {
                            onValueChange(it)
                            refreshCapsLock()
                        },
                        enabled = enabled,
                        singleLine = singleLine,
                        minLines = minLines,
                        interactionSource = interaction,
                        cursorBrush = SolidColor(SvColors.accent),
                        textStyle = (if (monospace || (isPassword && revealed)) SvType.mono else SvType.body)
                            .copy(color = SvColors.textPrimary),
                        visualTransformation = if (isPassword && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                            .onFocusChanged { if (it.isFocused) refreshCapsLock() }
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyUp) refreshCapsLock()
                                if (onSubmit != null && singleLine && event.type == KeyEventType.KeyDown &&
                                    (event.key == Key.Enter || event.key == Key.NumPadEnter)
                                ) {
                                    onSubmit(); true
                                } else false
                            }
                    )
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
        if (message != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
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
            if (value.isEmpty()) Text(placeholder, style = SvType.body.copy(color = SvColors.textMuted))
            CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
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
    Row(
        modifier = modifier
            .height(30.dp)
            .clip(SvShapes.pill)
            .background(background)
            .border(1.dp, if (selected) SvColors.borderStrong else SvColors.border, SvShapes.pill)
            .clickable(onClick = onClick)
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
