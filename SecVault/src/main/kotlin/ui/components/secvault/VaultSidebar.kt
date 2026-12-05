package ui.components.secvault

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import core.models.DefaultMenuItem
import core.security.SecurityContext
import ui.components.design.SvAvatar
import ui.components.design.SvIconButton
import ui.theme.*
import viewmodel.SecVaultScreenModel

fun DefaultMenuItem.icon(): ImageVector = when (this) {
    DefaultMenuItem.PASSWORDS -> Icons.Default.Lock
    DefaultMenuItem.CREDIT_CARD -> Icons.Default.CreditCard
    DefaultMenuItem.NOTES -> Icons.AutoMirrored.Filled.StickyNote2
}

/** Singular, lower-case name of the entry type ("password", "card", "note"). */
fun DefaultMenuItem.noun(): String = when (this) {
    DefaultMenuItem.PASSWORDS -> "password"
    DefaultMenuItem.CREDIT_CARD -> "card"
    DefaultMenuItem.NOTES -> "note"
}

/** Label used in the sidebar. */
fun DefaultMenuItem.navLabel(): String = when (this) {
    DefaultMenuItem.PASSWORDS -> "Logins"
    DefaultMenuItem.CREDIT_CARD -> "Credit Cards"
    DefaultMenuItem.NOTES -> "Private Notes"
}

@Composable
fun VaultSidebar(
    screenModel: SecVaultScreenModel,
    onSettings: () -> Unit,
    onLock: () -> Unit,
    onSignOut: () -> Unit,
    onHealth: () -> Unit = {},
    onProfile: () -> Unit = {},
) {
    val menuItems by screenModel.menuItems.collectAsState()
    val selected by screenModel.selectedMenuItem.collectAsState()
    val counts by screenModel.counts.collectAsState()
    val showDeleted by screenModel.showDeleted.collectAsState()
    val user = SecurityContext.authenticatedUser

    Column(Modifier.width(248.dp).fillMaxHeight().background(SvColors.sidebar)) {
        // Profile: picture, name and email; opens the Profile page.
        val profileInteraction = remember { MutableInteractionSource() }
        val profileHovered by profileInteraction.collectIsHoveredAsState()
        val displayName = core.ProfileState.profile.displayName ?: user?.userName.orEmpty()
        val email = core.ProfileState.email.ifBlank { user?.email.orEmpty() }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = SvSpace.md, end = SvSpace.md, top = SvSpace.lg, bottom = SvSpace.xl),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)
        ) {
            Row(
                    Modifier.weight(1f).clip(SvShapes.md)
                        .background(if (profileHovered) SvColors.hover else Color.Transparent)
                        .hoverable(profileInteraction)
                        .clickable(profileInteraction, indication = null, role = Role.Button, onClick = onProfile)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .padding(SvSpace.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SvSpace.md)
                ) {
                    val avatar = core.ProfileState.avatar
                    if (avatar != null) {
                        androidx.compose.foundation.Image(
                            avatar, "Profile picture", contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.svPopIn(0.7f).size(44.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .border(1.5.dp, SvColors.accent.copy(alpha = 0.6f), androidx.compose.foundation.shape.CircleShape)
                        )
                    } else {
                        SvAvatar(displayName.ifEmpty { "?" }, size = 44.dp, modifier = Modifier.svPopIn(0.7f))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            displayName, style = SvType.title.copy(color = SvColors.textPrimary, fontSize = 16.sp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            email, style = SvType.caption.copy(color = SvColors.highlight),
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            SvIconButton(Icons.AutoMirrored.Filled.Logout, "Sign out", onClick = onSignOut, tint = SvColors.danger, size = 32)
        }

        menuItems.forEachIndexed { index, item ->
            NavItem(
                modifier = Modifier.svEnter(index + 1, offset = 10.dp),
                icon = item.icon(),
                label = item.navLabel(),
                count = counts[item],
                selected = item == selected && !showDeleted,
                onClick = {
                    if (showDeleted) screenModel.toggleDeleted()
                    screenModel.selectMenuItem(item)
                }
            )
        }

        val groups by screenModel.groups.collectAsState()
        val selectedGroup by screenModel.selectedGroup.collectAsState()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (selected == DefaultMenuItem.PASSWORDS && !showDeleted && groups.isNotEmpty()) {
                Text(
                    "GROUPS", style = SvType.caption.copy(color = SvColors.textDisabled, fontSize = 11.sp),
                    modifier = Modifier.padding(start = SvSpace.xl, top = SvSpace.lg, bottom = SvSpace.xs)
                )
                GroupItem("All logins", depth = 0, selected = selectedGroup == null, icon = Icons.Default.FolderSpecial) {
                    screenModel.selectGroup(null)
                }
                groups.forEachIndexed { index, path ->
                    GroupItem(
                        label = core.service.Groups.name(path),
                        modifier = Modifier.svEnter(index, offset = 8.dp, stepMs = 25),
                        depth = core.service.Groups.depth(path) + 1,
                        selected = selectedGroup.equals(path, ignoreCase = true),
                        icon = if (selectedGroup.equals(path, ignoreCase = true)) Icons.Default.FolderOpen else Icons.Default.Folder
                    ) { screenModel.selectGroup(path) }
                }
            }
        }

        NavItem(Icons.Default.HealthAndSafety, "Password health", chevron = false, onClick = onHealth)
        NavItem(Icons.Default.Delete, "Trash", selected = showDeleted, chevron = false, onClick = screenModel::toggleDeleted)
        NavItem(Icons.Default.Settings, "Settings", chevron = false, onClick = onSettings)
        NavItem(Icons.Default.LockClock, "Lock vault", shortcut = "Ctrl+L", chevron = false, onClick = onLock)
        Text(
            "SecVault ${core.AppVersion.label}",
            style = SvType.caption.copy(color = SvColors.textDisabled, fontSize = 11.sp),
            modifier = Modifier.padding(start = SvSpace.xl, top = SvSpace.sm, bottom = SvSpace.md)
        )
    }
}

@Composable
private fun GroupItem(label: String, depth: Int, selected: Boolean, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .background(if (selected) SvColors.selected else if (hovered) SvColors.hover else Color.Transparent)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(start = SvSpace.xl + (depth * 14).dp, end = SvSpace.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)
    ) {
        Icon(icon, null, tint = if (selected) SvColors.highlight else SvColors.textMuted, modifier = Modifier.size(16.dp))
        Text(
            label, style = SvType.bodySmall.copy(color = if (selected) SvColors.textPrimary else SvColors.textSecondary),
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun NavItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    count: Int? = null,
    shortcut: String? = null,
    chevron: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background by animateColorAsState(
        when {
            selected -> SvColors.selected
            hovered -> SvColors.hover
            else -> Color.Transparent
        },
        tween(SvMotion.fast)
    )
    val textColor = if (selected) SvColors.textPrimary else SvColors.textSecondary
    val bar by animateFloatAsState(if (selected) 1f else 0f, svSpring())
    val iconScale by animateFloatAsState(if (selected) 1.12f else if (hovered) 1.06f else 1f, svSpring())
    val interactionPress = interaction

    Row(
        modifier = modifier
            .svPress(interactionPress, pressed = 0.98f)
            .fillMaxWidth()
            .height(52.dp)
            .background(background)
            .drawBehind {
                // Accent bar on the selected item grows from the middle.
                if (bar > 0.01f) {
                    val h = size.height * 0.5f * bar
                    drawRoundRect(
                        SvColors.accent,
                        topLeft = androidx.compose.ui.geometry.Offset(0f, (size.height - h) / 2),
                        size = androidx.compose.ui.geometry.Size(3.dp.toPx(), h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
                    )
                }
            }
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(start = SvSpace.xl, end = SvSpace.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SvSpace.md)
    ) {
        Icon(
            icon, null, tint = if (selected) SvColors.highlight else SvColors.textMuted,
            modifier = Modifier.size(20.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale }
        )
        Text(label, style = SvType.body.copy(color = textColor, fontSize = 15.sp), modifier = Modifier.weight(1f))
        if (count != null && count > 0) {
            // Counts roll up or down when they change.
            AnimatedContent(
                count,
                transitionSpec = {
                    val up = targetState > initialState
                    (slideInVertically(tween(svDuration(220), easing = SvEasing.Emphasized)) { if (up) it else -it } + fadeIn(tween(svDuration(220)))) togetherWith
                            (slideOutVertically(tween(svDuration(160))) { if (up) -it else it } + fadeOut(tween(svDuration(160))))
                },
                label = "count"
            ) { value ->
                Text(value.toString(), style = SvType.caption.copy(color = SvColors.textMuted))
            }
        }
        if (shortcut != null) Text(shortcut, style = SvType.caption.copy(color = SvColors.textDisabled))
        if (chevron) {
            val nudge by animateFloatAsState(if (hovered || selected) 3f else 0f, svSpring())
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = SvColors.textMuted,
                modifier = Modifier.size(20.dp).graphicsLayer { translationX = nudge * density }
            )
        }
    }
}
