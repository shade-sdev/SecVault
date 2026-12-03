package ui.components.forms

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import ui.components.design.*
import ui.theme.*

/**
 * Shared layout for create/edit screens: header with back, scrollable centered form, sticky action bar.
 * Ctrl+S saves, Esc goes back, and leaving with unsaved changes asks first.
 */
@Composable
fun EditorScaffold(
    title: String,
    subtitle: String,
    icon: ImageVector,
    saving: Boolean,
    dirty: Boolean,
    onSave: () -> Unit,
    onClose: () -> Unit,
    saveLabel: String = "Save",
    content: @Composable ColumnScope.() -> Unit,
) {
    var confirmDiscard by remember { mutableStateOf(false) }

    fun requestClose() {
        if (dirty && !saving) confirmDiscard = true else onClose()
    }

    LaunchedEffect(Unit) {
        AppShortcuts.events.collect { if (it == Shortcut.Save && !saving) onSave() }
    }

    Column(
        Modifier.fillMaxSize().background(SvColors.background).onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                requestClose(); true
            } else false
        }
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth().background(SvColors.panel).padding(horizontal = SvSpace.xl, vertical = SvSpace.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SvSpace.md)
        ) {
            SvIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back (Esc)", onClick = ::requestClose)
            Box(
                Modifier.size(40.dp).clip(SvShapes.md).background(SvColors.elevated),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, tint = SvColors.highlight, modifier = Modifier.size(20.dp)) }
            Column {
                Text(title, style = SvType.headline.copy(color = SvColors.textPrimary))
                Text(subtitle, style = SvType.caption.copy(color = SvColors.textMuted))
            }
        }
        SvDivider()

        // Body
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(SvSpace.xl),
                verticalArrangement = Arrangement.spacedBy(SvSpace.xl),
                content = content
            )
        }

        // Actions
        SvDivider()
        Row(
            modifier = Modifier.fillMaxWidth().background(SvColors.panel).padding(horizontal = SvSpace.xl, vertical = SvSpace.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)
        ) {
            Text(
                if (dirty) "Unsaved changes · Ctrl+S to save" else "Ctrl+S to save · Esc to go back",
                style = SvType.caption.copy(color = if (dirty) SvColors.warning else SvColors.textMuted),
                modifier = Modifier.weight(1f)
            )
            SvButton("Cancel", onClick = ::requestClose, style = SvButtonStyle.Secondary)
            SvButton(saveLabel, onClick = onSave, icon = Icons.Default.Check, loading = saving)
        }
    }

    if (confirmDiscard) {
        SvDialog(
            title = "Discard changes?",
            icon = Icons.Default.Warning,
            iconTint = SvColors.warning,
            onDismiss = { confirmDiscard = false },
            actions = {
                SvButton("Keep editing", onClick = { confirmDiscard = false }, style = SvButtonStyle.Secondary)
                SvButton("Discard", onClick = { confirmDiscard = false; onClose() }, style = SvButtonStyle.Danger)
            }
        ) {
            Text("Your changes haven't been saved.", style = SvType.body.copy(color = SvColors.textSecondary))
        }
    }
}

/** A titled group of fields inside an editor. */
@Composable
fun EditorSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SvSpace.md)) {
        SvSectionTitle(title)
        SvCard(Modifier.fillMaxWidth(), padding = SvSpace.lg) {
            Column(verticalArrangement = Arrangement.spacedBy(SvSpace.lg), content = content)
        }
    }
}
