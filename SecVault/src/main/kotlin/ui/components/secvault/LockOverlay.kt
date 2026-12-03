package ui.components.secvault

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.screenModelScope
import core.models.Result
import core.security.SecurityContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ui.components.design.*
import ui.theme.*
import viewmodel.SecVaultScreenModel

/**
 * Covers the vault while it is locked (after sign-in without unlock, Ctrl+L, the Lock button, or auto-lock).
 */
@Composable
fun LockOverlay(viewModel: SecVaultScreenModel, onSignOut: () -> Unit) {
    var masterPassword by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun unlock() {
        if (masterPassword.isBlank() || busy) return
        busy = true
        error = null
        viewModel.screenModelScope.launch(Dispatchers.IO) {
            when (val result = viewModel.setMasterPassword(masterPassword)) {
                is Result.Success -> {
                    masterPassword = ""
                    viewModel.onScreenShown()
                    launch { viewModel.backupJob() }
                }

                is Result.Error -> error = result.message
            }
            busy = false
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
            // Swallow clicks so nothing underneath is reachable while locked.
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.width(380.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SvSpace.lg)
        ) {
            Box(
                Modifier.size(64.dp).clip(SvShapes.lg).background(SvColors.elevated),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.Lock, null, tint = SvColors.highlight, modifier = Modifier.size(30.dp)) }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                Text("Vault locked", style = SvType.headline.copy(color = SvColors.textPrimary))
                Text(
                    "Enter your master password, ${SecurityContext.authenticatedUser?.userName ?: ""}.",
                    style = SvType.bodySmall.copy(color = SvColors.textSecondary),
                    textAlign = TextAlign.Center
                )
            }

            SvTextField(
                value = masterPassword,
                onValueChange = { masterPassword = it; error = null },
                label = "Master password",
                leadingIcon = Icons.Default.Lock,
                isPassword = true,
                error = error,
                focusRequester = focus,
                onSubmit = ::unlock,
                modifier = Modifier.fillMaxWidth()
            )

            SvButton(
                "Unlock",
                onClick = ::unlock,
                icon = Icons.Default.LockOpen,
                enabled = masterPassword.isNotBlank(),
                loading = busy,
                modifier = Modifier.fillMaxWidth().height(44.dp)
            )
            SvButton("Sign out", onClick = onSignOut, style = SvButtonStyle.Ghost)
        }
    }
}
