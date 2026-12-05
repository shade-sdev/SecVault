package ui.components.secvault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import core.autotype.AutoTypeService
import core.bestEffort
import core.models.view.PasswordView
import org.koin.java.KoinJavaComponent.getKoin
import ui.components.design.*
import ui.theme.SvColors
import ui.theme.SvSpace
import ui.theme.SvType

/**
 * Handles Auto-Type hotkey requests that need the user: choosing a login, or unlocking first.
 */
@Composable
fun AutoTypePicker() {
    val service = remember { getKoin().get<AutoTypeService>() }
    var request by remember { mutableStateOf<AutoTypeService.Request?>(null) }

    LaunchedEffect(service) {
        service.requests.collect {
            request = it
            WindowControls.bringToFront()
        }
    }

    when (val current = request) {
        is AutoTypeService.Request.Choose -> ChooseDialog(current, onDismiss = { request = null }) { entry ->
            request = null
            // Typing activates the other window and sleeps, so keep it off the UI thread.
            Thread { service.perform(current.target, entry) }.start()
        }

        AutoTypeService.Request.Unlock -> InfoDialog(
            "Unlock SecVault first",
            "Sign in and enter your master password, then switch back to the app and press Ctrl+Alt+A again."
        ) { request = null }

        is AutoTypeService.Request.Message -> InfoDialog("Auto-Type", current.text) { request = null }
        null -> {}
    }
}

@Composable
private fun ChooseDialog(request: AutoTypeService.Request.Choose, onDismiss: () -> Unit, onChoose: (PasswordView) -> Unit) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { bestEffort { focus.requestFocus() } }

    val pool = if (query.isBlank() && request.matches.isNotEmpty()) request.matches else request.all
    val shown = pool.filter {
        query.isBlank() || it.name.contains(query, true) || it.username.contains(query, true) ||
                it.email.contains(query, true) || it.website.contains(query, true)
    }

    SvDialog(
        title = "Auto-Type into \"${request.target.title.take(60)}\"",
        icon = Icons.Default.Keyboard,
        onDismiss = onDismiss,
        width = 520.dp,
        actions = { SvButton("Cancel", onClick = onDismiss, style = SvButtonStyle.Secondary) }
    ) {
        Text(
            if (request.matches.isEmpty()) "No login matches this window. Search for the one to use."
            else "${request.matches.size} logins match this window. Pick one, or search all logins.",
            style = SvType.bodySmall.copy(color = SvColors.textSecondary)
        )
        SvSearchField(query, { query = it }, "Search logins", focusRequester = focus, modifier = Modifier.fillMaxWidth())
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
            items(shown, key = { it.id }) { entry ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { onChoose(entry) }
                        .pointerHoverIcon(PointerIcon.Hand)
                        .padding(vertical = SvSpace.sm, horizontal = SvSpace.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SvSpace.md)
                ) {
                    SvAvatar(entry.name, size = 36.dp)
                    Column(Modifier.weight(1f)) {
                        Text(entry.name, style = SvType.label.copy(color = SvColors.textPrimary, fontSize = SvType.body.fontSize),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(entry.username.ifBlank { entry.email }, style = SvType.caption.copy(color = SvColors.textMuted),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                SvDivider()
            }
        }
        if (shown.isEmpty()) {
            Text("No logins found.", style = SvType.bodySmall.copy(color = SvColors.textMuted))
        }
    }
}

@Composable
private fun InfoDialog(title: String, message: String, onDismiss: () -> Unit) {
    SvDialog(
        title = title,
        icon = Icons.Default.Info,
        onDismiss = onDismiss,
        actions = { SvButton("OK", onClick = onDismiss) }
    ) {
        Text(message, style = SvType.body.copy(color = SvColors.textSecondary))
    }
}
