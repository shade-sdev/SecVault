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
import core.external.google.GoogleAppState
import core.models.UiState
import core.security.SecurityContext
import ui.components.design.*
import ui.screens.StrengthMeter
import ui.theme.*
import viewmodel.SettingScreenModel
import java.io.File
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
                Column(Modifier.fillMaxWidth().svEnter(0)) { SecuritySection(screenModel) }
                Column(Modifier.fillMaxWidth().svEnter(1)) { BackupSection(screenModel) }
                Column(Modifier.fillMaxWidth().svEnter(2)) { DataSection(screenModel) }
                Column(Modifier.fillMaxWidth().svEnter(3)) { AboutSection(screenModel) }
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
    var currentKeyFile by remember { mutableStateOf<File?>(null) }
    val state by screenModel.settingState.collectAsState()
    val security by screenModel.security.collectAsState()
    val mismatch = confirm.isNotEmpty() && confirm != new
    val needsKeyFile = security.keyFileRequired && currentKeyFile == null

    LaunchedEffect(Unit) { screenModel.refreshSecurity() }

    Section("Security", "How your vault is protected", Icons.Default.Shield) {
        Column(verticalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
            Text("Change master password", style = SvType.label.copy(color = SvColors.textPrimary, fontSize = SvType.body.fontSize))
            Text(
                "Your whole vault is re-encrypted with the new password. Your next backup uses it too.",
                style = SvType.caption.copy(color = SvColors.textMuted)
            )
        }
        SvTextField(current, { current = it }, "Current master password", leadingIcon = Icons.Default.Lock, isPassword = true, modifier = Modifier.fillMaxWidth())
        if (security.keyFileRequired) {
            KeyFilePicker("Current key file", currentKeyFile, onPick = { screenModel.pickAnyFile("Choose your current key file")?.let { currentKeyFile = it } })
        }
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
                enabled = current.isNotEmpty() && new.isNotEmpty() && confirm.isNotEmpty() && !mismatch && !needsKeyFile,
                loading = state is UiState.Loading,
                onClick = {
                    screenModel.changeMasterPassword(current, new, confirm, currentKeyFile) {
                        current = ""; new = ""; confirm = ""
                    }
                }
            )
        }

        SvDivider()
        KeyFileSettings(screenModel, security.keyFileRequired, state is UiState.Loading)

        SvDivider()
        YubiKeySettings(screenModel, security, state is UiState.Loading)

        SvDivider()
        val lockChoices = listOf(1, 5, 10, 15, 30, 60, 0)
        SettingRow("Auto-lock", "Lock the vault after this long without keyboard or mouse input. Lock any time with Ctrl+L.") {
            SvDropdown(
                label = "",
                items = lockChoices,
                selected = security.autoLockMinutes.takeIf { it in lockChoices },
                onSelect = screenModel::setAutoLock,
                itemLabel = { if (it == 0) "Never" else if (it == 1) "1 minute" else "$it minutes" },
                placeholder = "${security.autoLockMinutes} minutes",
                modifier = Modifier.width(160.dp)
            )
        }
        if (core.platform.Platform.isWindows) {
            SettingRow("Lock with Windows", "Also lock when Windows locks (Win+L), sleeps or hibernates.") {
                SvChip("On", selected = security.lockOnSessionLock, onClick = { screenModel.setLockOnSessionLock(true) })
                SvChip("Off", selected = !security.lockOnSessionLock, onClick = { screenModel.setLockOnSessionLock(false) })
            }
        }
        SettingRow("Clipboard", "Copied passwords and card details are cleared from the clipboard after 30 seconds.") {
            SvBadge("On", SvColors.success, SvColors.successContainer, Icons.Default.Check)
        }
    }
}

/**
 * Requires a YubiKey (HMAC-SHA1 challenge-response) to unlock, or stops requiring it.
 */
@Composable
private fun YubiKeySettings(screenModel: SettingScreenModel, security: SettingScreenModel.SecurityInfo, busy: Boolean) {
    var password by remember { mutableStateOf("") }
    var currentKeyFile by remember { mutableStateOf<File?>(null) }
    var slot by remember { mutableStateOf(2) }
    val enabled = security.yubiKeySlot != null

    Column(verticalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
            Text("YubiKey", style = SvType.label.copy(color = SvColors.textPrimary, fontSize = SvType.body.fontSize))
            if (enabled) SvBadge("Required (slot ${security.yubiKeySlot})", SvColors.success, SvColors.successContainer, Icons.Default.Check)
            else SvBadge("Not used", SvColors.textSecondary, SvColors.hover)
        }
        Text(
            "Unlocking also needs your YubiKey's challenge-response. Set up a slot first with YubiKey Manager: " +
                    "ykman otp chalresp --generate --touch 2. Program a second key with the same secret as a backup.",
            style = SvType.caption.copy(color = SvColors.textMuted)
        )
        security.yubiKeyUnavailable?.let {
            Text(it, style = SvType.caption.copy(color = SvColors.warning))
        }
    }

    SvTextField(password, { password = it }, "Master password", leadingIcon = Icons.Default.Lock, isPassword = true, modifier = Modifier.fillMaxWidth())
    if (security.keyFileRequired) {
        KeyFilePicker("Current key file", currentKeyFile, onPick = { screenModel.pickAnyFile("Choose your current key file")?.let { currentKeyFile = it } })
    }
    val ready = password.isNotEmpty() && (!security.keyFileRequired || currentKeyFile != null) && security.yubiKeyUnavailable == null && !busy
    fun done() { password = ""; currentKeyFile = null }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SvSpace.sm, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
        if (!enabled) {
            Text("Slot", style = SvType.caption.copy(color = SvColors.textMuted))
            SvChip("1", slot == 1, onClick = { slot = 1 })
            SvChip("2", slot == 2, onClick = { slot = 2 })
            Spacer(Modifier.weight(1f))
            SvButton("Use YubiKey", icon = Icons.Default.Key, enabled = ready, loading = busy,
                onClick = { screenModel.setYubiKey(password, currentKeyFile, slot, ::done) })
        } else {
            SvButton("Stop using YubiKey", style = SvButtonStyle.Danger, icon = Icons.Default.LinkOff, enabled = ready, loading = busy,
                onClick = { screenModel.setYubiKey(password, currentKeyFile, null, ::done) })
        }
    }
}

/**
 * Sets, replaces or removes the key file. Needs the master password (and the current key file, if any).
 */
@Composable
private fun KeyFileSettings(screenModel: SettingScreenModel, required: Boolean, busy: Boolean) {
    var password by remember { mutableStateOf("") }
    var currentKeyFile by remember { mutableStateOf<File?>(null) }
    var newKeyFile by remember { mutableStateOf<File?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
            Text("Key file", style = SvType.label.copy(color = SvColors.textPrimary, fontSize = SvType.body.fontSize))
            if (required) SvBadge("Required to unlock", SvColors.success, SvColors.successContainer, Icons.Default.Check)
            else SvBadge("Not used", SvColors.textSecondary, SvColors.hover)
        }
        Text(
            "A key file is a second factor: unlocking needs your master password and the file. Keep it off this PC " +
                    "(for example on a USB stick) and keep a backup: without it the vault can't be opened.",
            style = SvType.caption.copy(color = SvColors.textMuted)
        )
    }

    SvTextField(password, { password = it }, "Master password", leadingIcon = Icons.Default.Lock, isPassword = true, modifier = Modifier.fillMaxWidth())
    if (required) {
        KeyFilePicker("Current key file", currentKeyFile, onPick = { screenModel.pickAnyFile("Choose your current key file")?.let { currentKeyFile = it } })
    }
    KeyFilePicker(
        if (required) "New key file (to replace it)" else "Key file to use",
        newKeyFile,
        onPick = { screenModel.pickAnyFile("Choose a key file")?.let { newKeyFile = it } },
        onCreate = { screenModel.createKeyFile()?.let { newKeyFile = it } }
    )

    val ready = password.isNotEmpty() && (!required || currentKeyFile != null)
    fun done() { password = ""; currentKeyFile = null; newKeyFile = null }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SvSpace.sm, Alignment.End)) {
        if (required) {
            SvButton(
                "Stop using key file", style = SvButtonStyle.Danger, icon = Icons.Default.LinkOff,
                enabled = ready && !busy,
                onClick = { screenModel.changeKeyFile(password, currentKeyFile, null, ::done) }
            )
        }
        SvButton(
            if (required) "Replace key file" else "Use key file", icon = Icons.Default.VpnKey,
            enabled = ready && newKeyFile != null && !busy,
            loading = busy,
            onClick = { screenModel.changeKeyFile(password, currentKeyFile, newKeyFile, ::done) }
        )
    }
}

@Composable
private fun KeyFilePicker(label: String, file: File?, onPick: () -> Unit, onCreate: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
        Icon(Icons.Default.VpnKey, null, tint = SvColors.textMuted, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = SvType.caption.copy(color = SvColors.textMuted))
            Text(file?.absolutePath ?: "None chosen", style = SvType.body.copy(color = if (file == null) SvColors.textMuted else SvColors.textPrimary),
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        onCreate?.let { SvButton("Create new", onClick = it, style = SvButtonStyle.Ghost, icon = Icons.Default.Add) }
        SvButton("Choose…", onClick = onPick, style = SvButtonStyle.Secondary, icon = Icons.Default.FileOpen)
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
        SettingRow("Import", "Add entries from the import template, a SecVault export or a PassWraith export (.xlsx). Duplicates are skipped.") {
            SvButton("Template", icon = Icons.Default.Description, style = SvButtonStyle.Ghost, onClick = screenModel::onExportExcelTemplateDialog)
            SvButton("Import file", icon = Icons.Default.FileOpen, style = SvButtonStyle.Secondary, onClick = screenModel::onImportExcelDialog)
        }
        SvDivider()
        SettingRow("Export", "Save everything to an Excel file protected with your master password.") {
            SvButton("Export vault", icon = Icons.Default.SaveAlt, style = SvButtonStyle.Secondary, onClick = screenModel::exportVault)
        }
        SvDivider()
        var kdbxDialog by remember { mutableStateOf<KdbxMode?>(null) }
        SettingRow(
            "KeePass (.kdbx)",
            "Import from or export to KeePassXC, KeePass or KeeWeb. Groups, tags, attachments, TOTP and custom fields are kept."
        ) {
            SvButton("Import", icon = Icons.Default.FileOpen, style = SvButtonStyle.Ghost, onClick = {
                screenModel.pickKdbxFile()?.let { kdbxDialog = KdbxMode.Import(it) }
            })
            SvButton("Export", icon = Icons.Default.SaveAlt, style = SvButtonStyle.Secondary, onClick = { kdbxDialog = KdbxMode.Export })
        }
        kdbxDialog?.let { mode -> KdbxDialog(mode, screenModel, onDismiss = { kdbxDialog = null }) }
        SvDivider()
        SettingRow(
            "Import CSV",
            "Logins from KeePassXC, Bitwarden, Chrome, Edge or Firefox CSV exports. Duplicates are skipped."
        ) {
            SvButton("Import CSV", icon = Icons.Default.FileOpen, style = SvButtonStyle.Secondary, onClick = screenModel::importCsv)
        }
        SettingRow(
            "Export CSV",
            "Logins in KeePassXC's CSV layout. The file is NOT encrypted: delete it once you've imported it."
        ) {
            SvButton("Export CSV", icon = Icons.Default.SaveAlt, style = SvButtonStyle.Danger, onClick = screenModel::exportCsv)
        }
    }
}

private sealed interface KdbxMode {
    data class Import(val file: File) : KdbxMode
    data object Export : KdbxMode
}

/** Password and key file for a KeePass import or export. */
@Composable
private fun KdbxDialog(mode: KdbxMode, screenModel: SettingScreenModel, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var keyFile by remember { mutableStateOf<File?>(null) }
    val exporting = mode is KdbxMode.Export
    val mismatch = exporting && confirm.isNotEmpty() && confirm != password
    val ready = if (exporting) (password.isNotEmpty() && password == confirm) || (password.isEmpty() && confirm.isEmpty() && keyFile != null)
    else password.isNotEmpty() || keyFile != null

    SvDialog(
        title = if (exporting) "Export to KeePass" else "Import ${(mode as KdbxMode.Import).file.name}",
        icon = Icons.Default.Key,
        onDismiss = onDismiss,
        width = 520.dp,
        actions = {
            SvButton("Cancel", onClick = onDismiss, style = SvButtonStyle.Ghost)
            SvButton(if (exporting) "Export" else "Import", enabled = ready, icon = if (exporting) Icons.Default.SaveAlt else Icons.Default.FileOpen, onClick = {
                when (mode) {
                    is KdbxMode.Import -> screenModel.importKdbx(mode.file, password, keyFile)
                    KdbxMode.Export -> screenModel.exportKdbx(password, keyFile)
                }
                onDismiss()
            })
        }
    ) {
        Text(
            if (exporting) "Choose a password for the KeePass file. It's encrypted with Argon2id and AES-256, and opens in KeePassXC."
            else "Enter the KeePass file's password, and its key file if it uses one. Entries already in your vault are skipped.",
            style = SvType.body.copy(color = SvColors.textSecondary)
        )
        SvTextField(password, { password = it }, if (exporting) "New file password" else "File password", isPassword = true, leadingIcon = Icons.Default.Lock)
        if (exporting) {
            StrengthMeter(password)
            SvTextField(confirm, { confirm = it }, "Confirm password", isPassword = true, leadingIcon = Icons.Default.Lock,
                error = if (mismatch) "The passwords don't match." else null)
        }
        KeyFilePicker("Key file (optional)", keyFile, onPick = { keyFile = screenModel.pickAnyFile("Choose a key file") })
    }
}

@Composable
private fun AboutSection(screenModel: SettingScreenModel) {
    val security by screenModel.security.collectAsState()
    Section("About", "Version and where your data lives", Icons.Default.Info) {
        SettingRow("Version", "SecVault ${core.AppVersion.label}. Updates are installed by SecVaultUpdater when you start SecVault.") {}
        SettingRow("Vault", "Open file: ${core.VaultRegistry.current().path}. Each vault has its own account and master password.") {
            ui.components.VaultSwitcher()
        }
        SettingRow("Data folder", AppPaths.dataDir.absolutePath) {}
        SettingRow(
            "Encryption",
            "AES-256-GCM · ${security.kdf ?: "key derivation set on first unlock"}, per-user salt" +
                    if (security.keyFileRequired) " · key file" else ""
        ) {}
    }
}
