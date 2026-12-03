package ui.components.secvault

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.ui.material3.RichText
import core.models.DefaultMenuItem
import core.models.PasswordCategory
import core.models.SelectedCredential
import core.models.view.CreditCardView
import core.models.view.NoteView
import core.models.view.PasswordView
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
) {
    Box(modifier.fillMaxHeight().background(Color(0x0FFFFFFF))) {
        AnimatedContent(
            targetState = selection,
            transitionSpec = { fadeIn(tween(SvMotion.normal)) togetherWith fadeOut(tween(SvMotion.fast)) },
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
                    DetailsHeader(current, showDeleted, reuse, onFavorite, onEdit, onDelete, onRestore, onPurge, onAutoType, autoTypeAvailable)
                    current.password?.let { PasswordDetails(it, reuse[it.id] ?: 0, onCopied) }
                    current.creditCard?.let { CardDetails(it, onCopied) }
                    current.note?.let { NoteDetails(it) }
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
        SvAvatar(selection.getTitle(), size = 52.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
            Text(selection.getTitle(), style = SvType.title.copy(color = SvColors.textPrimary, fontSize = 18.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (selection.getDescription().isNotBlank()) {
                Text(selection.getDescription(), style = SvType.body.copy(color = SvColors.textSecondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                if (showDeleted) SvBadge("Deleted", SvColors.danger, SvColors.dangerContainer, Icons.Default.Delete)
                if (!readable) SvBadge("Can't decrypt", SvColors.warning, SvColors.warningContainer, Icons.Default.Warning)
                if (card?.isExpired == true) SvBadge("Expired", SvColors.danger, SvColors.dangerContainer, Icons.Default.EventBusy)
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
                tile = true
            )
            if (selection.password != null && autoTypeAvailable) {
                SvIconButton(Icons.Default.Keyboard, "Auto-Type into the previous window", onClick = onAutoType, tile = true)
            }
            SvIconButton(Icons.Default.Edit, "Edit", onClick = onEdit, tile = true)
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
    val clipboard = LocalClipboardManager.current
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
                val shown = if (secret && !revealed) "•".repeat(value.length.coerceIn(8, 16)) else value
                val style = (if (monospace || (secret && revealed)) SvType.mono else SvType.body)
                    .copy(color = if (link) SvColors.textPrimary else SvColors.textPrimary, fontSize = 16.sp)
                SelectionContainer(Modifier.weight(1f, fill = false)) {
                    if (multiline) Text(shown, style = style)
                    else Text(shown, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                        clipboard.copySecret(value)
                        copied = true
                        onCopied(label)
                    },
                    tint = if (copied) SvColors.success else SvColors.textPrimary,
                    size = 32,
                    tile = true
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
    runCatching {
        if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(URI(target))
    }
}
