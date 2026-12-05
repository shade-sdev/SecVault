package ui.components.secvault

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.ui.material3.RichText
import core.bestEffort
import core.models.DefaultMenuItem
import core.models.PasswordCategory
import core.models.SelectedCredential
import core.models.view.*
import core.security.PasswordStrength
import core.security.Totp
import kotlinx.coroutines.delay
import ui.components.copySecret
import ui.components.design.*
import ui.theme.*
import java.awt.Desktop
import java.net.URI
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")
private val dayFormat = DateTimeFormatter.ofPattern("d MMM yyyy")

/**
 * Right pane: the selected entry with its actions, or an empty state.
 */
@Composable
fun VaultDetails(
    selection: SelectedCredential,
    menu: DefaultMenuItem,
    showDeleted: Boolean,
    reuse: Map<java.util.UUID, Int>,
    onFavorite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
    onCopied: (String) -> Unit,
    modifier: Modifier = Modifier,
    onAutoType: () -> Unit = {},
    autoTypeAvailable: Boolean = false,
    history: List<PasswordHistoryView> = emptyList(),
    onRestoreVersion: (java.util.UUID) -> Unit = {},
    attachments: List<AttachmentView> = emptyList(),
    onAddAttachment: () -> Unit = {},
    onSaveAttachment: (AttachmentView) -> Unit = {},
    onDeleteAttachment: (AttachmentView) -> Unit = {},
    onSshAdd: () -> Unit = {},
    onSshRemove: () -> Unit = {},
    onClone: () -> Unit = {},
) {
    Box(modifier.fillMaxHeight().background(Color(0x0FFFFFFF))) {
        AnimatedContent(
            targetState = selection,
            // A new entry rises in while the old one fades away.
            transitionSpec = {
                (fadeIn(tween(svDuration(260), easing = SvEasing.Decelerate)) +
                        slideInVertically(tween(svDuration(320), easing = SvEasing.Emphasized)) { 18 }) togetherWith
                        fadeOut(tween(svDuration(120), easing = SvEasing.Accelerate))
            },
            contentKey = { it.getId() }
        ) { current ->
            if (!current.isSelected()) {
                SvEmptyState(
                    menu.icon(),
                    "Select a ${menu.noun()}",
                    "Pick one from the list to see its details. Use ↑ ↓ in the search box to move through the list."
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(horizontal = SvSpace.xxl, vertical = SvSpace.xl),
                    verticalArrangement = Arrangement.spacedBy(SvSpace.lg)
                ) {
                    // Sections cascade in, top to bottom.
                    Column(Modifier.fillMaxWidth().svEnter(0), verticalArrangement = Arrangement.spacedBy(SvSpace.lg)) {
                        DetailsHeader(current, showDeleted, reuse, onFavorite, onEdit, onClone, onDelete, onRestore, onPurge, onAutoType, autoTypeAvailable)
                    }
                    current.password?.let {
                        Column(Modifier.fillMaxWidth().svEnter(1), verticalArrangement = Arrangement.spacedBy(SvSpace.lg)) { PasswordDetails(it, reuse[it.id] ?: 0, onCopied) }
                        if (!showDeleted) {
                            Column(Modifier.fillMaxWidth().svEnter(2), verticalArrangement = Arrangement.spacedBy(SvSpace.lg)) { Attachments(it, attachments, onAddAttachment, onSaveAttachment, onDeleteAttachment, onSshAdd, onSshRemove) }
                            Column(Modifier.fillMaxWidth().svEnter(3), verticalArrangement = Arrangement.spacedBy(SvSpace.lg)) { PasswordHistory(history, onCopied, onRestoreVersion) }
                        }
                    }
                    current.creditCard?.let { Column(Modifier.fillMaxWidth().svEnter(1), verticalArrangement = Arrangement.spacedBy(SvSpace.lg)) { CardDetails(it, onCopied) } }
                    current.note?.let { Column(Modifier.fillMaxWidth().svEnter(1), verticalArrangement = Arrangement.spacedBy(SvSpace.lg)) { NoteDetails(it) } }
                }
            }
        }
    }
}

@Composable
private fun DetailsHeader(
    selection: SelectedCredential,
    showDeleted: Boolean,
    reuse: Map<java.util.UUID, Int>,
    onFavorite: () -> Unit,
    onEdit: () -> Unit,
    onClone: () -> Unit,
    onDelete: () -> Unit,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
    onAutoType: () -> Unit,
    autoTypeAvailable: Boolean,
) {
    val password = selection.password
    val card = selection.creditCard
    val readable = password?.readable ?: card?.readable ?: selection.note?.readable ?: true

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.lg)) {
        SvAvatar(
            selection.getTitle(), size = 52.dp,
            icon = password?.let { EntryIcons.forKey(it.icon) },
            iconTint = SvColors.highlight
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
            Text(selection.getTitle(), style = SvType.title.copy(color = SvColors.textPrimary, fontSize = 18.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (selection.getDescription().isNotBlank()) {
                Text(selection.getDescription(), style = SvType.body.copy(color = SvColors.textSecondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                if (showDeleted) SvBadge("Deleted", SvColors.danger, SvColors.dangerContainer, Icons.Default.Delete)
                if (!readable) SvBadge("Can't decrypt", SvColors.warning, SvColors.warningContainer, Icons.Default.Warning)
                if (card?.isExpired == true) SvBadge("Expired", SvColors.danger, SvColors.dangerContainer, Icons.Default.EventBusy)
                if (password?.isExpired() == true) SvBadge("Expired", SvColors.danger, SvColors.dangerContainer, Icons.Default.EventBusy)
                if (password != null && (reuse[password.id] ?: 0) > 0) SvBadge("Reused", SvColors.warning, SvColors.warningContainer, Icons.Default.ContentCopy)
                if (password != null && password.password.isNotEmpty() && PasswordStrength.evaluate(password.password).percent < 50) {
                    SvBadge("Weak", SvColors.warning, SvColors.warningContainer, Icons.Default.GppMaybe)
                }
            }
        }

        if (showDeleted) {
            SvButton("Restore", onClick = onRestore, icon = Icons.Default.Restore, style = SvButtonStyle.Secondary)
            SvButton("Delete forever", onClick = onPurge, icon = Icons.Default.DeleteForever, style = SvButtonStyle.Danger)
        } else {
            SvIconButton(
                if (selection.isFavorite()) Icons.Default.Star else Icons.Default.StarOutline,
                if (selection.isFavorite()) "Remove from favorites" else "Add to favorites",
                onClick = onFavorite,
                tint = if (selection.isFavorite()) SvColors.highlight else SvColors.textSecondary,
                tile = true,
                modifier = Modifier.svBump(selection.isFavorite(), to = 1.3f)
            )
            if (selection.password != null && autoTypeAvailable) {
                SvIconButton(Icons.Default.Keyboard, "Auto-Type into the previous window", onClick = onAutoType, tile = true)
            }
            SvIconButton(Icons.Default.Edit, "Edit", onClick = onEdit, tile = true)
            if (readable) SvIconButton(Icons.Default.LibraryAdd, "Clone (Ctrl+D): a new entry with the same name, website and group", onClick = onClone, tile = true)
            SvIconButton(Icons.Default.Delete, "Move to trash", onClick = onDelete, tile = true)
        }
    }
}

@Composable
private fun PasswordDetails(view: PasswordView, reusedIn: Int, onCopied: (String) -> Unit) {
    val strength = remember(view.password) { PasswordStrength.evaluate(view.password) }

    SvDivider()
    Column {
        DetailField("Username", view.username, onCopied)
        DetailField("Password", view.password, onCopied, secret = true)
        DetailField("E-Mail Address", view.email, onCopied)
        DetailField("Website", view.website, onCopied, link = true)
        view.customFields.filterNot { core.security.Passkey.isPasskeyField(it.name) }.forEach { field ->
            DetailField(field.name, field.value, onCopied, secret = field.protected)
        }
        DetailField("Notes", view.notes, onCopied, multiline = true)
        view.expires?.let { expires ->
            DetailField(if (view.isExpired()) "Expired on" else "Expires", expires.format(dayFormat), onCopied)
        }
        if (Totp.parse(view.totp) != null) {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = SvSpace.lg), verticalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
                    Text("One-Time Code", style = SvType.body.copy(color = SvColors.textMuted, fontSize = 16.sp))
                    TotpCode(view.totp, onCopied = { onCopied("One-time code") })
                }
                SvDivider()
            }
        }
    }

    if (view.password.isNotEmpty()) {
        SvCard(Modifier.fillMaxWidth()) {
            SvSectionTitle("Password health")
            Spacer(Modifier.height(SvSpace.md))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.md)) {
                LinearProgressIndicator(
                    progress = { strength.percent / 100f },
                    color = strengthColor(strength.percent),
                    trackColor = SvColors.elevated,
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier.weight(1f).height(6.dp)
                )
                Text("${strength.label} · ${strength.percent}%", style = SvType.label.copy(color = strengthColor(strength.percent)))
            }
            if (reusedIn > 0) {
                Spacer(Modifier.height(SvSpace.md))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
                    Icon(Icons.Default.Warning, null, tint = SvColors.warning, modifier = Modifier.size(16.dp))
                    Text(
                        "Also used by $reusedIn other ${if (reusedIn == 1) "entry" else "entries"}. Use a unique password for each site.",
                        style = SvType.bodySmall.copy(color = SvColors.textSecondary)
                    )
                }
            }
        }
    }

    remember(view.customFields) { core.security.Passkey.from(view.customFields) }?.let { passkey ->
        PasskeyPanel(passkey, onCopied)
    }

    if (view.group.isNotBlank() || view.tags.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.sm), verticalAlignment = Alignment.CenterVertically) {
            if (view.group.isNotBlank()) SvBadge(view.group, SvColors.textSecondary, SvColors.hover, Icons.Default.Folder)
            view.tags.forEach { SvBadge("#$it", SvColors.highlight, SvColors.hover) }
        }
    }

    val categories = view.category.split(",").mapNotNull { name -> PasswordCategory.entries.find { it.name == name.trim() } }
    if (categories.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
            SvSectionTitle("Categories")
            Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
                categories.forEach { SvBadge(it.value, SvColors.textSecondary, SvColors.hover) }
            }
        }
    }

    Metadata(view.created, view.updated)
}

/**
 * A passkey stored on the login (KeePassXC-compatible). The private key never leaves the vault and isn't shown.
 */
@Composable
private fun PasskeyPanel(passkey: core.security.Passkey, onCopied: (String) -> Unit) {
    val algorithm = remember(passkey) { passkey.algorithmName() }
    SvCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
            Icon(Icons.Default.Fingerprint, null, tint = SvColors.highlight, modifier = Modifier.size(18.dp))
            SvSectionTitle("Passkey")
            SvBadge(algorithm, SvColors.textSecondary, SvColors.hover)
        }
        Spacer(Modifier.height(SvSpace.sm))
        DetailField("Site", passkey.relyingParty, onCopied)
        DetailField("Account", passkey.username, onCopied)
        DetailField("Credential ID", passkey.credentialId, onCopied)
        Spacer(Modifier.height(SvSpace.sm))
        Text(
            "The private key stays encrypted in the vault. Signing in with it on websites needs the SecVault browser extension; " +
                    "it moves to and from KeePassXC through KDBX import and export.",
            style = SvType.bodySmall.copy(color = SvColors.textMuted)
        )
    }
}

/**
 * Files attached to a login, plus SSH agent buttons when one of them is the login's SSH key.
 */
@Composable
private fun Attachments(
    view: PasswordView,
    attachments: List<AttachmentView>,
    onAdd: () -> Unit,
    onSave: (AttachmentView) -> Unit,
    onDelete: (AttachmentView) -> Unit,
    onSshAdd: () -> Unit,
    onSshRemove: () -> Unit,
) {
    var confirm by remember { mutableStateOf<AttachmentView?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
        SvSectionTitle("Attachments${if (attachments.isEmpty()) "" else " (${attachments.size})"}") {
            SvButton("Attach file", onClick = onAdd, style = SvButtonStyle.Ghost, icon = Icons.Default.AttachFile)
        }
        if (attachments.isNotEmpty()) {
            SvCard(Modifier.fillMaxWidth()) {
                attachments.forEachIndexed { index, file ->
                    if (index > 0) SvDivider()
                    val isSshKey = view.sshAgent?.attachment == file.name
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SvSpace.md),
                        modifier = Modifier.padding(vertical = SvSpace.sm)
                    ) {
                        Icon(
                            if (isSshKey) Icons.Default.VpnKey else Icons.AutoMirrored.Filled.InsertDriveFile, null,
                            tint = if (isSshKey) SvColors.highlight else SvColors.textMuted, modifier = Modifier.size(18.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (file.readable) file.name else "(can't be decrypted)",
                                style = SvType.label.copy(color = SvColors.textPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                listOfNotNull(formatSize(file.size), "SSH key".takeIf { isSshKey }).joinToString(" · "),
                                style = SvType.caption.copy(color = SvColors.textMuted)
                            )
                        }
                        if (isSshKey) {
                            SvIconButton(Icons.AutoMirrored.Filled.Login, "Add to SSH agent", onClick = onSshAdd, size = 30, tile = true)
                            SvIconButton(Icons.AutoMirrored.Filled.Logout, "Remove from SSH agent", onClick = onSshRemove, size = 30, tile = true)
                        }
                        SvIconButton(Icons.Default.Download, "Save a copy", onClick = { onSave(file) }, size = 30, tile = true)
                        SvIconButton(Icons.Default.Delete, "Remove attachment", onClick = { confirm = file }, size = 30, tile = true)
                    }
                }
            }
        }
    }

    confirm?.let { file ->
        SvDialog(
            title = "Remove ${file.name}?",
            onDismiss = { confirm = null },
            icon = Icons.Default.Delete,
            actions = {
                SvButton("Cancel", onClick = { confirm = null }, style = SvButtonStyle.Ghost)
                SvButton("Remove", onClick = { onDelete(file); confirm = null }, style = SvButtonStyle.Danger, icon = Icons.Default.Delete)
            }
        ) {
            Text("The file is deleted from your vault. This can't be undone.", style = SvType.body.copy(color = SvColors.textSecondary))
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}

/**
 * Earlier versions of a login, newest first, each with its password and a button to put it back.
 */
@Composable
private fun PasswordHistory(
    history: List<PasswordHistoryView>,
    onCopied: (String) -> Unit,
    onRestoreVersion: (java.util.UUID) -> Unit,
) {
    if (history.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<PasswordHistoryView?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
        SvSectionTitle("History (${history.size})") {
            SvButton(if (expanded) "Hide" else "Show", onClick = { expanded = !expanded }, style = SvButtonStyle.Ghost)
        }
        if (expanded) {
            SvCard(Modifier.fillMaxWidth()) {
                history.forEachIndexed { index, version ->
                    if (index > 0) SvDivider()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SvSpace.md),
                        modifier = Modifier.padding(vertical = SvSpace.sm)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Until ${version.changed.format(dateFormat)}", style = SvType.label.copy(color = SvColors.textPrimary))
                            Text(
                                listOf(version.name, version.username.ifBlank { version.email }).filter { it.isNotBlank() }.joinToString(" · "),
                                style = SvType.caption.copy(color = SvColors.textMuted),
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        HistorySecret(version.password, onCopied)
                        SvButton("Restore", onClick = { confirm = version }, style = SvButtonStyle.Secondary, icon = Icons.Default.Restore)
                    }
                }
            }
        }
    }

    confirm?.let { version ->
        SvDialog(
            title = "Restore this version?",
            onDismiss = { confirm = null },
            icon = Icons.Default.Restore,
            actions = {
                SvButton("Cancel", onClick = { confirm = null }, style = SvButtonStyle.Ghost)
                SvButton("Restore", onClick = {
                    onRestoreVersion(version.id)
                    confirm = null
                }, icon = Icons.Default.Restore)
            }
        ) {
            Text(
                "The login goes back to how it was until ${version.changed.format(dateFormat)}. " +
                        "Its current values are kept in the history, so you can switch back.",
                style = SvType.body.copy(color = SvColors.textSecondary)
            )
        }
    }
}

@Composable
private fun HistorySecret(password: String, onCopied: (String) -> Unit) {
    var revealed by remember(password) { mutableStateOf(false) }
    Text(
        if (revealed) password else "•".repeat(8),
        style = SvType.mono.copy(color = SvColors.textSecondary),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 160.dp)
    )
    SvIconButton(
        if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
        if (revealed) "Hide old password" else "Show old password",
        onClick = { revealed = !revealed }, size = 30, tile = true
    )
    SvIconButton(Icons.Default.ContentCopy, "Copy old password", onClick = {
        copySecret(password)
        onCopied("Old password")
    }, size = 30, tile = true)
}

@Composable
private fun CardDetails(view: CreditCardView, onCopied: (String) -> Unit) {
    CardPreview(view)
    Column {
        DetailField("Card Number", view.number, onCopied, secret = true, monospace = true)
        DetailField("Expiry Date", view.expiryDate, onCopied)
        DetailField("CVC", view.cvc, onCopied, secret = true)
        DetailField("PIN", view.pin, onCopied, secret = true)
        DetailField("Card Owner", view.ownerName, onCopied)
        if (view.notes.isNotBlank()) DetailField("Notes", view.notes, onCopied, multiline = true)
    }
    Metadata(view.created, view.updated)
}

@Composable
private fun CardPreview(view: CreditCardView) {
    Column(
        modifier = Modifier
            .width(340.dp)
            .height(200.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(SvBrushes.card)
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
            .padding(SvSpace.xl),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(view.name, style = SvType.title.copy(color = Color.White), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.Contactless, null, tint = Color.White.copy(alpha = 0.8f))
        }
        Box(Modifier.size(width = 42.dp, height = 30.dp).clip(SvShapes.sm).background(Color(0xFFE5C77A).copy(alpha = 0.85f)))
        Text(
            "•••• •••• •••• " + view.number.filter(Char::isDigit).takeLast(4),
            style = SvType.mono.copy(color = Color.White, fontSize = 18.sp, letterSpacing = 2.sp)
        )
        Row {
            Column(Modifier.weight(1f)) {
                Text("CARD HOLDER", style = SvType.caption.copy(color = Color.White.copy(alpha = 0.6f), fontSize = 9.sp))
                Text(view.ownerName.uppercase(), style = SvType.label.copy(color = Color.White), maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("EXPIRES", style = SvType.caption.copy(color = Color.White.copy(alpha = 0.6f), fontSize = 9.sp))
                Text(view.expiryDate, style = SvType.label.copy(color = if (view.isExpired) Color(0xFFFFA4A6) else Color.White))
            }
        }
    }
}

@OptIn(com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi::class)
@Composable
private fun NoteDetails(view: NoteView) {
    val state = rememberSvRichTextState()
    LaunchedEffect(view.id, view.content) { state.setMarkdown(view.content) }

    SvCard(Modifier.fillMaxWidth().heightIn(min = 200.dp)) {
        if (view.content.isBlank()) {
            Text("This note is empty.", style = SvType.body.copy(color = SvColors.textMuted))
        } else {
            SelectionContainer {
                RichText(state = state, color = SvColors.textPrimary, style = SvType.body, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    Metadata(view.created, view.updated)
}

/**
 * One labelled value: muted label above, value with small tile actions right after it (reveal, open, copy).
 * Copying shows a check for a moment.
 */
@Composable
private fun DetailField(
    label: String,
    value: String,
    onCopied: (String) -> Unit,
    secret: Boolean = false,
    monospace: Boolean = false,
    link: Boolean = false,
    multiline: Boolean = false,
) {
    if (value.isBlank()) return
    var revealed by remember(value) { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = SvSpace.lg), verticalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
            Text(label, style = SvType.body.copy(color = SvColors.textMuted, fontSize = 16.sp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
                SelectionContainer(Modifier.weight(1f, fill = false)) {
                    // Dots and the revealed secret crossfade.
                    Crossfade(revealed, animationSpec = tween(svDuration(180)), label = "reveal") { isRevealed ->
                        val text = if (secret && !isRevealed) "•".repeat(value.length.coerceIn(8, 16)) else value
                        val textStyle = (if (monospace || (secret && isRevealed)) SvType.mono else SvType.body)
                            .copy(color = SvColors.textPrimary, fontSize = 16.sp)
                        if (multiline) Text(text, style = textStyle)
                        else Text(text, style = textStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.width(SvSpace.xs))
                if (secret) {
                    SvIconButton(
                        if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        if (revealed) "Hide $label" else "Show $label",
                        onClick = { revealed = !revealed }, size = 32, tile = true
                    )
                }
                if (link) {
                    SvIconButton(Icons.AutoMirrored.Filled.OpenInNew, "Open website", onClick = { openUrl(value) }, size = 32, tile = true)
                }
                SvIconButton(
                    if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                    if (copied) "Copied" else "Copy $label",
                    onClick = {
                        copySecret(value)
                        copied = true
                        onCopied(label)
                    },
                    tint = if (copied) SvColors.success else SvColors.textPrimary,
                    size = 32,
                    tile = true,
                    modifier = Modifier.svBump(copied)
                )
            }
        }
        SvDivider()
    }
}

@Composable
private fun Metadata(created: LocalDateTime, updated: LocalDateTime) {
    Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.xl), modifier = Modifier.padding(horizontal = SvSpace.xs)) {
        MetaItem(Icons.Default.Schedule, "Created", created.format(dateFormat))
        MetaItem(Icons.Default.Update, "Modified", updated.format(dateFormat))
    }
}

@Composable
private fun MetaItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.xs + 2.dp)) {
        Icon(icon, null, tint = SvColors.textMuted, modifier = Modifier.size(14.dp))
        Text("$label $value", style = SvType.caption.copy(color = SvColors.textMuted))
    }
}

fun strengthColor(percent: Int): Color = when {
    percent < 30 -> SvColors.danger
    percent < 50 -> Color(0xFFE8955C)
    percent < 70 -> SvColors.warning
    else -> SvColors.success
}

private fun openUrl(url: String) {
    val target = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
    bestEffort {
        if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(URI(target))
    }
}
