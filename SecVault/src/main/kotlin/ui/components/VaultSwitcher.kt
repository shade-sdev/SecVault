package ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import core.FileDialogs
import core.VaultRegistry
import ui.components.design.*
import ui.theme.SvColors
import ui.theme.SvShapes
import ui.theme.SvSpace
import ui.theme.SvType
import java.io.File

/**
 * Shows the open vault and lets the user switch to another vault file, create one, or open an existing one.
 * Switching restarts SecVault on the chosen file.
 */
@Composable
fun VaultSwitcher(modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf<File?>(null) }
    var confirmSwitch by remember { mutableStateOf<VaultRegistry.Vault?>(null) }
    val current = remember { VaultRegistry.current() }
    val vaults = remember(open) { VaultRegistry.vaults() }

    Box(modifier) {
        Row(
            modifier = Modifier.clip(SvShapes.pill).background(SvColors.elevated).border(1.dp, SvColors.border, SvShapes.pill)
                .clickable { open = true }.pointerHoverIcon(PointerIcon.Hand)
                .padding(horizontal = SvSpace.md, vertical = SvSpace.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)
        ) {
            Icon(Icons.Default.Inventory2, null, tint = SvColors.highlight, modifier = Modifier.size(16.dp))
            Text(current.name, style = SvType.label.copy(color = SvColors.textPrimary))
            Icon(Icons.Default.ArrowDropDown, "Switch vault", tint = SvColors.textMuted, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(open, onDismissRequest = { open = false }, modifier = Modifier.background(SvColors.surfaceSolid)) {
            vaults.forEach { vault ->
                val isCurrent = vault.path.equals(current.path, ignoreCase = true)
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(vault.name, style = SvType.bodySmall.copy(color = SvColors.textPrimary))
                            Text(vault.path, style = SvType.caption.copy(color = SvColors.textMuted), maxLines = 1)
                        }
                    },
                    leadingIcon = { Icon(Icons.Default.Inventory2, null, tint = if (isCurrent) SvColors.highlight else SvColors.textMuted, modifier = Modifier.size(16.dp)) },
                    trailingIcon = if (isCurrent) {
                        { Icon(Icons.Default.Check, null, tint = SvColors.highlight, modifier = Modifier.size(16.dp)) }
                    } else null,
                    onClick = {
                        open = false
                        if (!isCurrent) confirmSwitch = vault
                    }
                )
            }
            SvDivider()
            DropdownMenuItem(
                text = { Text("New vault…", style = SvType.bodySmall.copy(color = SvColors.textPrimary)) },
                leadingIcon = { Icon(Icons.Default.Add, null, tint = SvColors.textMuted, modifier = Modifier.size(16.dp)) },
                onClick = {
                    open = false
                    FileDialogs.save("Create a new vault file", "New vault.db", "db")?.let { file ->
                        if (file.exists()) confirmSwitch = VaultRegistry.add(file.nameWithoutExtension, file) else creating = file
                    }
                }
            )
            DropdownMenuItem(
                text = { Text("Open vault file…", style = SvType.bodySmall.copy(color = SvColors.textPrimary)) },
                leadingIcon = { Icon(Icons.Default.FolderOpen, null, tint = SvColors.textMuted, modifier = Modifier.size(16.dp)) },
                onClick = {
                    open = false
                    FileDialogs.open("Open a SecVault vault (.db)")?.let { file -> confirmSwitch = VaultRegistry.add(file.nameWithoutExtension, file) }
                }
            )
        }
    }

    creating?.let { file ->
        var name by remember { mutableStateOf(file.nameWithoutExtension) }
        SvDialog(
            title = "Create a vault",
            icon = Icons.Default.Inventory2,
            onDismiss = { creating = null },
            actions = {
                SvButton("Cancel", onClick = { creating = null }, style = SvButtonStyle.Ghost)
                SvButton("Create and open", icon = Icons.Default.Check, enabled = name.isNotBlank(), onClick = {
                    val vault = VaultRegistry.add(name, file)
                    VaultRegistry.setCurrent(vault)
                    VaultRegistry.restartApplication()
                })
            }
        ) {
            Text(
                "A separate vault in ${file.name}, with its own account and master password. " +
                        "SecVault restarts to open it, and you'll create the account there.",
                style = SvType.body.copy(color = SvColors.textSecondary)
            )
            SvTextField(name, { name = it }, "Vault name", leadingIcon = Icons.AutoMirrored.Filled.Label)
        }
    }

    confirmSwitch?.let { vault ->
        SvDialog(
            title = "Open ${vault.name}?",
            icon = Icons.Default.Inventory2,
            onDismiss = { confirmSwitch = null },
            actions = {
                SvButton("Cancel", onClick = { confirmSwitch = null }, style = SvButtonStyle.Ghost)
                SvButton("Restart and open", icon = Icons.Default.RestartAlt, onClick = {
                    VaultRegistry.setCurrent(vault)
                    VaultRegistry.restartApplication()
                })
            }
        ) {
            Text(
                "SecVault restarts to open ${vault.path}. The current vault is locked first.",
                style = SvType.body.copy(color = SvColors.textSecondary)
            )
        }
    }
}
