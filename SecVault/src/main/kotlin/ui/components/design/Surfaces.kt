package ui.components.design

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ui.theme.*

/** Bordered surface for grouping related content. */
@Composable
fun SvCard(
    modifier: Modifier = Modifier,
    padding: Dp = SvSpace.lg,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .clip(SvShapes.lg)
            .background(SvColors.card)
            .border(1.dp, SvColors.border, SvShapes.lg)
            .padding(padding),
        content = content
    )
}

/** Small uppercase heading above a group of fields. */
@Composable
fun SvSectionTitle(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = SvType.label.copy(color = SvColors.textMuted, letterSpacing = 1.sp), modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun SvDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(SvColors.border))
}

/** Dark glass tile with the entry's first letter (or an icon). */
@Composable
fun SvAvatar(
    name: String,
    size: Dp = 40.dp,
    icon: ImageVector? = null,
    iconTint: Color = SvColors.textPrimary,
    modifier: Modifier = Modifier
) {
    val initial = name.trim().firstOrNull()?.uppercase() ?: "?"

    Box(
        modifier = modifier.size(size).clip(RoundedSquare(size)).background(SvColors.elevated)
            .border(1.dp, SvColors.border, RoundedSquare(size)),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Icon(icon, null, tint = iconTint, modifier = Modifier.size(size * 0.5f))
        } else {
            Text(initial, style = SvType.title.copy(color = SvColors.textPrimary, fontSize = (size.value * 0.42f).sp))
        }
    }
}

private fun RoundedSquare(size: Dp) = androidx.compose.foundation.shape.RoundedCornerShape(size * 0.28f)

/** Small colored label, e.g. "Expired", "Reused". Always pair color with text. */
@Composable
fun SvBadge(text: String, color: Color, container: Color, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.clip(SvShapes.pill).background(container).padding(horizontal = SvSpace.sm, vertical = SvSpace.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)
    ) {
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(12.dp))
        Text(text, style = SvType.caption.copy(color = color, fontSize = 11.sp), maxLines = 1)
    }
}

/** Centered illustration-free empty state with an optional action. */
@Composable
fun SvEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(SvSpace.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.svEnter(0).svFloat().size(56.dp).clip(SvShapes.lg).background(SvColors.card).border(1.dp, SvColors.border, SvShapes.lg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = SvColors.textMuted, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(SvSpace.lg))
        Text(title, style = SvType.title.copy(color = SvColors.textPrimary), textAlign = TextAlign.Center, modifier = Modifier.svEnter(1))
        Spacer(Modifier.height(SvSpace.xs))
        Text(message, style = SvType.bodySmall.copy(color = SvColors.textMuted), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 300.dp).svEnter(2))
        if (action != null) {
            Spacer(Modifier.height(SvSpace.lg))
            Column(Modifier.svEnter(3)) { action() }
        }
    }
}

/** Skeleton row shown while a list loads. */
@Composable
fun SvSkeletonRow() {
    val transition = rememberInfiniteTransition()
    val shift by transition.animateFloat(0f, 1000f, infiniteRepeatable(tween(1200, easing = LinearEasing)))
    val brush = Brush.linearGradient(
        listOf(SvColors.card, SvColors.elevated, SvColors.card),
        start = androidx.compose.ui.geometry.Offset(shift - 300f, 0f),
        end = androidx.compose.ui.geometry.Offset(shift, 0f)
    )
    Row(
        Modifier.fillMaxWidth().height(60.dp).padding(horizontal = SvSpace.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(36.dp).clip(SvShapes.md).background(brush))
        Spacer(Modifier.width(SvSpace.md))
        Column(verticalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
            Box(Modifier.width(140.dp).height(10.dp).clip(SvShapes.pill).background(brush))
            Box(Modifier.width(90.dp).height(8.dp).clip(SvShapes.pill).background(brush))
        }
    }
}

/** Modal dialog with title, optional icon, content and an action row (actions right-aligned). */
@Composable
fun SvDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color = SvColors.accent,
    width: Dp = 440.dp,
    dismissible: Boolean = true,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = { if (dismissible) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = dismissible, dismissOnClickOutside = dismissible)
    ) {
        Column(
            modifier = modifier
                .svPopIn()
                .width(width)
                .clip(SvShapes.xl)
                .background(SvColors.surfaceSolid)
                .border(1.dp, SvColors.border, SvShapes.xl)
                .padding(SvSpace.xl),
            verticalArrangement = Arrangement.spacedBy(SvSpace.lg)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.md)) {
                if (icon != null) {
                    Box(
                        Modifier.size(36.dp).clip(SvShapes.md).background(iconTint.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) { Icon(icon, null, tint = iconTint, modifier = Modifier.size(20.dp)) }
                }
                Text(title, style = SvType.title.copy(color = SvColors.textPrimary), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            content()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SvSpace.sm, Alignment.End),
                content = actions
            )
        }
    }
}

/** Semi-transparent overlay with a spinner for blocking operations. */
@Composable
fun SvLoadingOverlay(text: String = "Working…") {
    Box(Modifier.fillMaxSize().background(SvColors.scrim), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(SvSpace.md), modifier = Modifier.svPopIn()) {
            CircularProgressIndicator(color = SvColors.accent, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
            Text(text, style = SvType.bodySmall.copy(color = SvColors.textSecondary))
        }
    }
}
