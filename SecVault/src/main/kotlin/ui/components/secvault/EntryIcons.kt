package ui.components.secvault

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import core.models.EntryIcon
import ui.components.design.SvTooltip
import ui.theme.SvColors
import ui.theme.SvShapes
import ui.theme.SvSpace

/** Material icon for each [EntryIcon]. */
object EntryIcons {

    fun vector(icon: EntryIcon): ImageVector = when (icon) {
        EntryIcon.KEY -> Icons.Default.Key
        EntryIcon.WEB -> Icons.Default.Language
        EntryIcon.EMAIL -> Icons.Default.Email
        EntryIcon.CHAT -> Icons.AutoMirrored.Filled.Chat
        EntryIcon.BANK -> Icons.Default.AccountBalance
        EntryIcon.MONEY -> Icons.Default.Payments
        EntryIcon.SHOP -> Icons.Default.ShoppingCart
        EntryIcon.SERVER -> Icons.Default.Dns
        EntryIcon.TERMINAL -> Icons.Default.Terminal
        EntryIcon.SSH -> Icons.Default.VpnKey
        EntryIcon.WIFI -> Icons.Default.Wifi
        EntryIcon.SETTINGS -> Icons.Default.Settings
        EntryIcon.DISK -> Icons.Default.Storage
        EntryIcon.COMPUTER -> Icons.Default.Computer
        EntryIcon.PHONE -> Icons.Default.PhoneAndroid
        EntryIcon.GAME -> Icons.Default.SportsEsports
        EntryIcon.IDENTITY -> Icons.Default.Badge
        EntryIcon.ACCOUNT -> Icons.Default.ManageAccounts
        EntryIcon.CERTIFICATE -> Icons.Default.VerifiedUser
        EntryIcon.LOCK -> Icons.Default.Lock
        EntryIcon.NOTE -> Icons.Default.Description
        EntryIcon.BOOK -> Icons.AutoMirrored.Filled.MenuBook
        EntryIcon.TOOL -> Icons.Default.Build
        EntryIcon.HOME -> Icons.Default.Home
        EntryIcon.STAR -> Icons.Default.Star
        EntryIcon.CAMERA -> Icons.Default.PhotoCamera
        EntryIcon.PACKAGE -> Icons.Default.Inventory2
        EntryIcon.CLOCK -> Icons.Default.Schedule
        EntryIcon.WARNING -> Icons.Default.Warning
        EntryIcon.FOLDER -> Icons.Default.Folder
        EntryIcon.LINUX -> Icons.Default.DeveloperBoard
        EntryIcon.APPLE -> Icons.Default.PhoneIphone
    }

    /** The icon for a stored key, or null to show the first letter. */
    fun forKey(key: String?): ImageVector? = EntryIcon.fromKey(key)?.let(::vector)
}

/** Grid of icons; clicking the selected one again clears it (back to the first letter). */
@Composable
fun EntryIconPicker(selected: String, onSelect: (String) -> Unit) {
    val rows = EntryIcon.entries.chunked(11)
    Column(verticalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                row.forEach { icon ->
                    val isSelected = icon.key == selected
                    SvTooltip(icon.label) {
                        Box(
                            modifier = Modifier.size(36.dp).clip(SvShapes.sm)
                                .background(if (isSelected) SvColors.selected else Color.Transparent)
                                .border(1.dp, if (isSelected) SvColors.accent else SvColors.border, SvShapes.sm)
                                .clickable { onSelect(if (isSelected) "" else icon.key) }
                                .pointerHoverIcon(PointerIcon.Hand),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                EntryIcons.vector(icon), icon.label,
                                tint = if (isSelected) SvColors.highlight else SvColors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
