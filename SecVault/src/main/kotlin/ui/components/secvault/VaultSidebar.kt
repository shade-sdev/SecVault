package ui.components.secvault

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import ui.components.design.WindowControls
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
) {
    val menuItems by screenModel.menuItems.collectAsState()
    val selected by screenModel.selectedMenuItem.collectAsState()
    val counts by screenModel.counts.collectAsState()
    val showDeleted by screenModel.showDeleted.collectAsState()
    val user = SecurityContext.authenticatedUser

    Column(Modifier.width(248.dp).fillMaxHeight().background(SvColors.sidebar)) {
        // Profile
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = SvSpace.xl, end = SvSpace.md, top = SvSpace.xl, bottom = SvSpace.xxl),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SvSpace.md)
        ) {
            SvAvatar(user?.userName ?: "?", size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    user?.userName ?: "", style = SvType.title.copy(color = SvColors.textPrimary, fontSize = 16.sp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    user?.email ?: "", style = SvType.caption.copy(color = SvColors.highlight),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            SvIconButton(Icons.AutoMirrored.Filled.Logout, "Sign out", onClick = onSignOut, tint = SvColors.danger, size = 32)
        }

        menuItems.forEach { item ->
            NavItem(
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
                groups.forEach { path ->
                    GroupItem(
                        core.service.Groups.name(path), depth = core.service.Groups.depth(path) + 1,
                        selected = selectedGroup.equals(path, ignoreCase = true),
                        icon = if (selectedGroup.equals(path, ignoreCase = true)) Icons.Default.FolderOpen else Icons.Default.Folder
                    ) { screenModel.selectGroup(path) }
                }
            }
        }

        NavItem(Icons.Default.HealthAndSafety, "Password health", chevron = false, onClick = onHealth)
        NavItem(Icons.Default.Delete, "Trash", selected = showDeleted, chevron = false, onClick = screenModel::toggleDeleted)
        NavItem(Icons.Default.Settings, "Settings", chevron = false, onClick = onSettings)
        NavItem(Icons.Default.Fullscreen, "Full screen", shortcut = "F11", chevron = false, onClick = { WindowControls.toggleFullscreen() })
        NavItem(Icons.Default.LockClock, "Lock vault", shortcut = "Ctrl+L", chevron = false, onClick = onLock)
        Spacer(Modifier.height(SvSpace.md))
    }
}

@Composable
private fun GroupItem(label: String, depth: Int, selected: Boolean, icon: ImageVector, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier = Modifier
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(background)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(start = SvSpace.xl, end = SvSpace.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SvSpace.md)
    ) {
        Icon(icon, null, tint = if (selected) SvColors.highlight else SvColors.textMuted, modifier = Modifier.size(20.dp))
        Text(label, style = SvType.body.copy(color = textColor, fontSize = 15.sp), modifier = Modifier.weight(1f))
        if (count != null && count > 0) {
            Text(count.toString(), style = SvType.caption.copy(color = SvColors.textMuted))
        }
        if (shortcut != null) Text(shortcut, style = SvType.caption.copy(color = SvColors.textDisabled))
        if (chevron) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = SvColors.textMuted, modifier = Modifier.size(20.dp))
        }
    }
}
