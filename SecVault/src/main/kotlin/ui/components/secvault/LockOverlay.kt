package ui.components.secvault

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VpnKey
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
import core.bestEffort
import core.models.Result
import core.security.SecurityContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ui.components.design.SvButton
import ui.components.design.SvButtonStyle
import ui.components.design.SvTextField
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
    val keyFileRequired = remember { viewModel.keyFileRequired() }
    var keyFile by remember { mutableStateOf(if (keyFileRequired) LastKeyFile.load() else null) }
    val yubiKeySlot = remember { viewModel.yubiKeySlot() }

    LaunchedEffect(Unit) { bestEffort { focus.requestFocus() } }

    fun unlock() {
        if (masterPassword.isBlank() || busy) return
        if (keyFileRequired && keyFile == null) {
            error = "Choose your key file."
            return
        }
        busy = true
        error = null
        viewModel.screenModelScope.launch(Dispatchers.IO) {
            when (val result = viewModel.setMasterPassword(masterPassword, keyFile.takeIf { keyFileRequired })) {
                is Result.Success -> {
                    masterPassword = ""
                    if (keyFileRequired) LastKeyFile.save(keyFile)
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
            // The padlock pops in, floats gently, and shakes with a wrong password.
            Box(
                Modifier.svPopIn(0.6f).svFloat().svShake(error).size(64.dp).clip(SvShapes.lg).background(SvColors.elevated),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.Lock, null, tint = SvColors.highlight, modifier = Modifier.size(30.dp)) }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(SvSpace.xs), modifier = Modifier.svEnter(1)) {
                Text("Vault locked", style = SvType.headline.copy(color = SvColors.textPrimary))
                Text(
                    "Enter your master password, ${core.ProfileState.profile.displayName ?: SecurityContext.authenticatedUser?.userName ?: ""}.",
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
                modifier = Modifier.fillMaxWidth().svEnter(2)
            )

            if (keyFileRequired) {
                Row(
                    Modifier.fillMaxWidth().clip(SvShapes.md).background(SvColors.elevated).padding(SvSpace.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)
                ) {
                    Icon(Icons.Default.VpnKey, null, tint = SvColors.textMuted, modifier = Modifier.size(18.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Key file", style = SvType.caption.copy(color = SvColors.textMuted))
                        Text(
                            keyFile?.name ?: "Choose your key file",
                            style = SvType.bodySmall.copy(color = if (keyFile == null) SvColors.textMuted else SvColors.textPrimary),
                            maxLines = 1
                        )
                    }
                    SvButton("Choose…", style = SvButtonStyle.Secondary, onClick = {
                        val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Choose your key file", java.awt.FileDialog.LOAD)
                        dialog.isVisible = true
                        val dir = dialog.directory
                        val name = dialog.file
                        if (dir != null && name != null) {
                            keyFile = java.io.File(dir, name)
                            error = null
                        }
                    })
                }
            }

            if (yubiKeySlot != null) {
                Row(
                    Modifier.fillMaxWidth().clip(SvShapes.md).background(SvColors.elevated).padding(SvSpace.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)
                ) {
                    Icon(Icons.Default.Usb, null, tint = SvColors.highlight, modifier = Modifier.size(18.dp))
                    Text(
                        if (busy) "Touch your YubiKey if it blinks…" else "Insert your YubiKey (slot $yubiKeySlot) before unlocking.",
                        style = SvType.bodySmall.copy(color = SvColors.textSecondary)
                    )
                }
            }

            SvButton(
                "Unlock",
                onClick = ::unlock,
                icon = Icons.Default.LockOpen,
                enabled = masterPassword.isNotBlank(),
                loading = busy,
                modifier = Modifier.fillMaxWidth().height(44.dp).svEnter(3)
            )
            SvButton("Sign out", onClick = onSignOut, style = SvButtonStyle.Ghost)
        }
    }
}

/**
 * Remembers where the key file was (its path only, never its contents), so it is preselected next time.
 */
private object LastKeyFile {
    private val prefs = java.util.prefs.Preferences.userRoot().node("secvault")
    private const val KEY = "lastKeyFilePath"

    fun load(): java.io.File? = prefs.get(KEY, null)?.let { java.io.File(it) }?.takeIf { it.isFile }
    fun save(file: java.io.File?) = runCatching { if (file == null) prefs.remove(KEY) else prefs.put(KEY, file.absolutePath) }
}
