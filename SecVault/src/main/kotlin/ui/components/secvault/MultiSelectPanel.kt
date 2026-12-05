package ui.components.secvault

import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.LabelOff
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import core.models.DefaultMenuItem
import ui.components.design.*
import ui.theme.*
import viewmodel.SecVaultScreenModel

private enum class BulkDialog { Group, AddTags, RemoveTag, Purge }

/**
 * Replaces the details pane while several entries are selected (Ctrl/Shift-click or the row check boxes), with
 * the actions that apply to all of them.
 */
@Composable
fun MultiSelectPanel(
    screenModel: SecVaultScreenModel,
    count: Int,
    menu: DefaultMenuItem,
    showDeleted: Boolean,
    onDone: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dialog by remember { mutableStateOf<BulkDialog?>(null) }
    val noun = if (count == 1) menu.noun() else menu.noun() + "s"
    val logins = menu == DefaultMenuItem.PASSWORDS

    Box(modifier.fillMaxHeight().background(Color(0x0FFFFFFF)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(SvSpace.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SvSpace.lg)
        ) {
            Icon(Icons.Default.Checklist, null, tint = SvColors.highlight, modifier = Modifier.size(48.dp).svPopIn(0.5f).svBump(count, 1.15f))
            // The count rolls as rows are added or removed.
            androidx.compose.animation.AnimatedContent(
                count,
                transitionSpec = {
                    (androidx.compose.animation.fadeIn(tween(svDuration(200))) + androidx.compose.animation.slideInVertically(tween(svDuration(220))) { if (targetState > initialState) it / 2 else -it / 2 }) togetherWith
                            androidx.compose.animation.fadeOut(tween(svDuration(120)))
                },
                label = "count"
            ) { n -> Text("$n ${if (n == 1) menu.noun() else menu.noun() + "s"} selected", style = SvType.title.copy(color = SvColors.textPrimary)) }
            Text(
                "Ctrl+click adds or removes one, Shift+click selects a range. Click an entry without a key to go back to one.",
                style = SvType.bodySmall.copy(color = SvColors.textMuted), textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(SvSpace.sm))

            @Composable
            fun Action(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, style: SvButtonStyle = SvButtonStyle.Secondary, onClick: () -> Unit) =
                SvButton(label, onClick = onClick, icon = icon, style = style, modifier = Modifier.fillMaxWidth())

            if (showDeleted) {
                Action("Restore $count $noun", Icons.Default.Restore) { screenModel.bulkRestore(onDone) }
                Action("Delete forever", Icons.Default.DeleteForever, SvButtonStyle.Danger) { dialog = BulkDialog.Purge }
            } else {
                Action("Add to favorites", Icons.Default.Star) { screenModel.bulkFavorite(true, onDone) }
                Action("Remove from favorites", Icons.Default.StarOutline) { screenModel.bulkFavorite(false, onDone) }
                if (logins) {
                    Action("Move to group…", Icons.AutoMirrored.Filled.DriveFileMove) { dialog = BulkDialog.Group }
                    Action("Add tags…", Icons.Default.Sell) { dialog = BulkDialog.AddTags }
                    if (screenModel.checkedTags().isNotEmpty()) Action("Remove a tag…", Icons.AutoMirrored.Filled.LabelOff) { dialog = BulkDialog.RemoveTag }
                }
                Action("Move to trash", Icons.Default.Delete, SvButtonStyle.Danger) { screenModel.bulkDelete(onDone) }
            }
            SvButton("Clear selection", onClick = screenModel::clearChecked, icon = Icons.Default.Close, style = SvButtonStyle.Ghost)
        }
    }

    when (dialog) {
        BulkDialog.Group -> {
            val groups by screenModel.groups.collectAsState()
            TextChoiceDialog(
                title = "Move $count $noun to a group",
                icon = Icons.AutoMirrored.Filled.DriveFileMove,
                label = "Group",
                helper = "Use / for sub-groups. Leave empty for the top level.",
                suggestions = groups,
                confirm = "Move",
                allowEmpty = true,
                onDismiss = { dialog = null },
                onConfirm = { dialog = null; screenModel.bulkMoveToGroup(it, onDone) }
            )
        }

        BulkDialog.AddTags -> {
            val tags by screenModel.tags.collectAsState()
            TextChoiceDialog(
                title = "Add tags to $count $noun",
                icon = Icons.Default.Sell,
                label = "Tags",
                helper = "Separate tags with commas. Existing tags are kept.",
                suggestions = tags,
                confirm = "Add tags",
                appendSuggestions = true,
                onDismiss = { dialog = null },
                onConfirm = { dialog = null; screenModel.bulkAddTags(it, onDone) }
            )
        }

        BulkDialog.RemoveTag -> SvDialog(
            title = "Remove a tag from $count $noun",
            icon = Icons.AutoMirrored.Filled.LabelOff,
            onDismiss = { dialog = null },
            actions = { SvButton("Cancel", onClick = { dialog = null }, style = SvButtonStyle.Ghost) }
        ) {
            Text("Choose the tag to remove:", style = SvType.body.copy(color = SvColors.textSecondary))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                screenModel.checkedTags().forEach { tag ->
                    SvChip("#$tag", selected = false, onClick = { dialog = null; screenModel.bulkRemoveTag(tag, onDone) })
                }
            }
        }

        BulkDialog.Purge -> SvDialog(
            title = "Delete $count $noun forever?",
            icon = Icons.Default.DeleteForever,
            iconTint = SvColors.danger,
            onDismiss = { dialog = null },
            actions = {
                SvButton("Cancel", onClick = { dialog = null }, style = SvButtonStyle.Secondary)
                SvButton("Delete forever", style = SvButtonStyle.Danger, onClick = { dialog = null; screenModel.bulkPurge(onDone) })
            }
        ) {
            Text(
                "They're removed from the database with their history and attachments, and can't be restored.",
                style = SvType.body.copy(color = SvColors.textSecondary)
            )
        }

        null -> {}
    }
}

/** A dialog with one text field and clickable suggestions (existing groups or tags). */
@Composable
private fun TextChoiceDialog(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    helper: String,
    suggestions: List<String>,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    allowEmpty: Boolean = false,
    appendSuggestions: Boolean = false,
) {
    var value by remember { mutableStateOf("") }
    SvDialog(
        title = title,
        icon = icon,
        onDismiss = onDismiss,
        actions = {
            SvButton("Cancel", onClick = onDismiss, style = SvButtonStyle.Ghost)
            SvButton(confirm, icon = Icons.Default.Check, enabled = allowEmpty || value.isNotBlank(), onClick = { onConfirm(value.trim()) })
        }
    ) {
        SvTextField(value, { value = it }, label, leadingIcon = icon)
        Text(helper, style = SvType.caption.copy(color = SvColors.textMuted))
        if (suggestions.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                suggestions.forEach { suggestion ->
                    SvChip(if (appendSuggestions) "#$suggestion" else suggestion, selected = false, onClick = {
                        value = if (appendSuggestions && value.isNotBlank()) "${value.trimEnd().trimEnd(',')}, $suggestion" else suggestion
                    })
                }
            }
        }
    }
}
