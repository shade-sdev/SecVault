package ui.components.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import core.AppPaths
import core.AppState
import core.external.google.GoogleAppState
import core.models.UiState
import core.security.SecurityContext
import ui.components.design.*
import ui.screens.StrengthMeter
import ui.theme.*
import viewmodel.SettingScreenModel
import java.time.format.DateTimeFormatter

@Composable
fun SettingScreenContent(screenModel: SettingScreenModel) {
    val navigator = LocalNavigator.current

    Column(Modifier.fillMaxSize().background(SvColors.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(SvColors.panel).padding(horizontal = SvSpace.xl, vertical = SvSpace.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SvSpace.md)
        ) {
            SvIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = { navigator?.pop() })
            Column {
                Text("Settings", style = SvType.headline.copy(color = SvColors.textPrimary))
                Text("Security, backups and your data", style = SvType.caption.copy(color = SvColors.textMuted))
            }
        }
        SvDivider()

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(SvSpace.xl),
                verticalArrangement = Arrangement.spacedBy(SvSpace.xl)
            ) {
                SecuritySection(screenModel)
                BackupSection(screenModel)
                DataSection(screenModel)
                AboutSection()
            }
        }
    }
}

@Composable
private fun Section(title: String, description: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SvSpace.md)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.md)) {
            Box(
                Modifier.size(32.dp).clip(SvShapes.md).background(SvColors.elevated),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, tint = SvColors.highlight, modifier = Modifier.size(18.dp)) }
            Column {
                Text(title, style = SvType.title.copy(color = SvColors.textPrimary))
                Text(description, style = SvType.caption.copy(color = SvColors.textMuted))
            }
        }
        SvCard(Modifier.fillMaxWidth(), padding = SvSpace.lg) {
            Column(verticalArrangement = Arrangement.spacedBy(SvSpace.lg), content = content)
        }
    }
}

/** A label/description on the left and controls on the right. */
@Composable
private fun SettingRow(title: String, description: String, trailing: @Composable RowScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.lg)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = SvType.label.copy(color = SvColors.textPrimary, fontSize = SvType.body.fontSize))
            Text(description, style = SvType.caption.copy(color = SvColors.textMuted))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.sm), verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}

@Composable
private fun SecuritySection(screenModel: SettingScreenModel) {
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val state by screenModel.settingState.collectAsState()
    val mismatch = confirm.isNotEmpty() && confirm != new

    Section("Security", "How your vault is protected", Icons.Default.Shield) {
        Column(verticalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
            Text("Change master password", style = SvType.label.copy(color = SvColors.textPrimary, fontSize = SvType.body.fontSize))
            Text(
                "Your whole vault is re-encrypted with the new password. Your next backup uses it too.",
                style = SvType.caption.copy(color = SvColors.textMuted)
            )
        }
        SvTextField(current, { current = it }, "Current master password", leadingIcon = Icons.Default.Lock, isPassword = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.lg)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
                SvTextField(new, { new = it }, "New master password", leadingIcon = Icons.Default.Key, isPassword = true,
                    helper = "At least 8 characters", modifier = Modifier.fillMaxWidth())
                StrengthMeter(new)
            }
            SvTextField(confirm, { confirm = it }, "Confirm new password", leadingIcon = Icons.Default.Key, isPassword = true,
                error = if (mismatch) "Passwords don't match" else null, modifier = Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            SvButton(
                "Change master password",
                icon = Icons.Default.Sync,
                enabled = current.isNotEmpty() && new.isNotEmpty() && confirm.isNotEmpty() && !mismatch,
                loading = state is UiState.Loading,
                onClick = { screenModel.changeMasterPassword(current, new, confirm) { current = ""; new = ""; confirm = "" } }
            )
        }

        SvDivider()
        SettingRow("Auto-lock", "The vault locks after ${AppState.AUTO_LOCK_MILLIS / 60_000} minutes without activity. Lock any time with Ctrl+L.") {
            SvBadge("On", SvColors.success, SvColors.successContainer, Icons.Default.Check)
        }
        SettingRow("Clipboard", "Copied passwords and card details are cleared from the clipboard after 30 seconds.") {
            SvBadge("On", SvColors.success, SvColors.successContainer, Icons.Default.Check)
        }
    }
}

@Composable
private fun BackupSection(screenModel: SettingScreenModel) {
    val googleState by screenModel.googleAppState.collectAsState()
    val shareEmail by screenModel.shareEmail.collectAsState()
    val confirmed by screenModel.shareEmailConfirmed.collectAsState()
    val lastBackup by screenModel.lastBackup.collectAsState()
    val state by screenModel.settingState.collectAsState()
    var confirmCleanup by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    val busy = state is UiState.Loading

    LaunchedEffect(Unit) { screenModel.loadShareEmail() }

    Section("Google Drive backup", "One encrypted file, updated whenever your vault changes", Icons.Default.CloudUpload) {
        // Status
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.md)) {
            when (googleState) {
                is GoogleAppState.Authenticated -> SvBadge("Connected", SvColors.success, SvColors.successContainer, Icons.Default.CloudDone)
                is GoogleAppState.Authenticating -> SvBadge("Connecting…", SvColors.accent, SvColors.accentContainer, Icons.Default.Sync)
                is GoogleAppState.AuthenticationError -> SvBadge("Connection failed", SvColors.danger, SvColors.dangerContainer, Icons.Default.CloudOff)
                else -> SvBadge("Not connected", SvColors.textSecondary, SvColors.elevated, Icons.Default.CloudOff)
            }
            Column(Modifier.weight(1f)) {
                SecurityContext.getGoogleAccountDisplayName?.let {
                    Text(it, style = SvType.caption.copy(color = SvColors.textSecondary))
                }
                Text(
                    lastBackup?.let { "Last backup ${it.format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))}" } ?: "No backup yet",
                    style = SvType.caption.copy(color = SvColors.textMuted)
                )
            }
            SvButton("Back up now", icon = Icons.Default.Backup, loading = busy, onClick = screenModel::initBackup)
        }

        SvDivider()
        SettingRow("Service account key", "Upload the JSON key of the Google service account that stores backups, then connect.") {
            SvButton("Upload key", icon = Icons.Default.UploadFile, style = SvButtonStyle.Secondary, onClick = screenModel::onJsonDialog)
            SvButton("Connect", icon = Icons.Default.Link, style = SvButtonStyle.Secondary, onClick = screenModel::authenticateGoogleDrive)
        }

        SvDivider()
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(SvSpace.md)) {
            SvTextField(
                shareEmail, screenModel::onShareEmailChange, "Share backups with", leadingIcon = Icons.Default.Email,
                helper = if (confirmed) "Backups are shared with this address only." else "Confirm this address before the first backup.",
                modifier = Modifier.weight(1f)
            )
            Column {
                Spacer(Modifier.height(22.dp)) // align with the field, below its label
                SvButton(if (confirmed) "Confirmed" else "Confirm", icon = Icons.Default.Check, enabled = !confirmed,
                    style = SvButtonStyle.Secondary, onClick = screenModel::confirmShareEmail)
            }
        }

        SvDivider()
        SettingRow("Start a new backup folder", "The next backup creates a fresh folder and file.") {
            SvButton("New folder", style = SvButtonStyle.Ghost, onClick = { confirmReset = true })
        }
        SettingRow("Delete old backups", "Removes folders and dated copies left by older versions. Keeps the current backup.") {
            SvButton("Delete old backups", icon = Icons.Default.DeleteSweep, style = SvButtonStyle.Danger, onClick = { confirmCleanup = true })
        }
    }

    if (confirmCleanup) {
        SvDialog(
            title = "Delete old backups?", icon = Icons.Default.DeleteSweep, iconTint = SvColors.danger,
            onDismiss = { confirmCleanup = false },
            actions = {
                SvButton("Cancel", style = SvButtonStyle.Secondary, onClick = { confirmCleanup = false })
                SvButton("Delete", style = SvButtonStyle.Danger, onClick = { confirmCleanup = false; screenModel.deleteOldBackups() })
            }
        ) {
            Text(
                "Old backup folders and dated copies in the service account's Drive are deleted permanently. Your current backup file is kept. This can't be undone.",
                style = SvType.body.copy(color = SvColors.textSecondary)
            )
        }
    }

    if (confirmReset) {
        SvDialog(
            title = "Start a new backup folder?", icon = Icons.Default.CreateNewFolder,
            onDismiss = { confirmReset = false },
            actions = {
                SvButton("Cancel", style = SvButtonStyle.Secondary, onClick = { confirmReset = false })
                SvButton("New folder", onClick = { confirmReset = false; screenModel.resetFolderId() })
            }
        ) {
            Text(
                "SecVault forgets the current folder; the next backup creates a new one. The old folder stays in Drive until you delete old backups.",
                style = SvType.body.copy(color = SvColors.textSecondary)
            )
        }
    }
}

@Composable
private fun DataSection(screenModel: SettingScreenModel) {
    Section("Import & export", "Move entries in and out of SecVault", Icons.Default.ImportExport) {
        SettingRow("Import", "Add entries from the import template or a SecVault export. Duplicates are skipped.") {
            SvButton("Template", icon = Icons.Default.Description, style = SvButtonStyle.Ghost, onClick = screenModel::onExportExcelTemplateDialog)
            SvButton("Import file", icon = Icons.Default.FileOpen, style = SvButtonStyle.Secondary, onClick = screenModel::onImportExcelDialog)
        }
        SvDivider()
        SettingRow("Export", "Save everything to an Excel file protected with your master password.") {
            SvButton("Export vault", icon = Icons.Default.SaveAlt, style = SvButtonStyle.Secondary, onClick = screenModel::exportVault)
        }
    }
}

@Composable
private fun AboutSection() {
    Section("About", "Where your data lives", Icons.Default.Info) {
        SettingRow("Data folder", AppPaths.baseDir.absolutePath) {}
        SettingRow("Encryption", "AES-256-GCM · PBKDF2-HMAC-SHA256, 600,000 iterations, per-user salt") {}
    }
}
