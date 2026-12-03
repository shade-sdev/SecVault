package ui.components.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import ui.theme.*

enum class SvButtonStyle { Primary, Secondary, Ghost, Danger }

/**
 * Text button with optional leading icon. One Primary per screen; Danger for destructive actions.
 */
@Composable
fun SvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: SvButtonStyle = SvButtonStyle.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val active = enabled && !loading

    val (base, hover, content, border) = when (style) {
        SvButtonStyle.Primary -> listOf(SvColors.accent, SvColors.accentHover, SvColors.onAccent, Color.Transparent)
        SvButtonStyle.Secondary -> listOf(SvColors.card, SvColors.hover, SvColors.textPrimary, SvColors.border)
        SvButtonStyle.Ghost -> listOf(Color.Transparent, SvColors.hover, SvColors.textSecondary, Color.Transparent)
        SvButtonStyle.Danger -> listOf(Color.Transparent, SvColors.dangerContainer, SvColors.danger, SvColors.danger.copy(alpha = 0.5f))
    }
    val background by animateColorAsState(if (hovered && active) hover else base, tween(SvMotion.fast))

    Row(
        modifier = modifier
            .height(38.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(SvShapes.md)
            .background(background)
            .border(1.dp, border, SvShapes.md)
            .hoverable(interaction)
            .clickable(interaction, indication = null, enabled = active, role = Role.Button, onClick = onClick)
            .pointerHoverIcon(if (active) PointerIcon.Hand else PointerIcon.Default)
            .padding(horizontal = SvSpace.lg),
        horizontalArrangement = Arrangement.spacedBy(SvSpace.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when {
            loading -> CircularProgressIndicator(color = content, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            icon != null -> Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        }
        Text(text, style = SvType.label.copy(color = content))
    }
}

/**
 * Icon-only button. Always has a tooltip (its accessible label), a 36dp hit area and a hover state.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SvIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = SvColors.textSecondary,
    enabled: Boolean = true,
    size: Int = 36,
    /** Square dark tile behind the icon, as used for actions next to values. */
    tile: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background by animateColorAsState(
        when {
            hovered && enabled -> SvColors.hover
            tile -> SvColors.elevated
            else -> Color.Transparent
        },
        tween(SvMotion.fast)
    )

    SvTooltip(label) {
        Box(
            modifier = modifier
                .size(size.dp)
                .clip(if (tile) SvShapes.sm else SvShapes.md)
                .background(background)
                .hoverable(interaction)
                .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (enabled) tint else SvColors.textDisabled,
                modifier = Modifier.size((size * 0.52f).dp)
            )
        }
    }
}

/**
 * Hover tooltip used for icon buttons and truncated text.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SvTooltip(text: String, content: @Composable () -> Unit) {
    TooltipArea(
        tooltip = {
            Box(
                modifier = Modifier
                    .clip(SvShapes.sm)
                    .background(SvColors.surfaceSolid)
                    .border(1.dp, SvColors.border, SvShapes.sm)
                    .padding(horizontal = SvSpace.sm, vertical = SvSpace.xs)
            ) {
                Text(text, style = SvType.caption.copy(color = SvColors.textPrimary))
            }
        },
        delayMillis = 450,
        tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(0.dp, 18.dp))
    ) {
        content()
    }
}
