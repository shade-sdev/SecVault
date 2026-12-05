package ui.screens

import androidx.compose.runtime.rememberCoroutineScope

import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.withContext

import kotlinx.coroutines.launch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.koinScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import com.dokar.sonner.ToastType
import com.dokar.sonner.Toaster
import com.dokar.sonner.rememberToasterState
import core.models.DefaultMenuItem
import core.models.FormType
import core.models.UiState
import ui.components.design.*
import ui.components.forms.passwordmgnt.CreditCardForm
import ui.components.forms.passwordmgnt.NoteForm
import ui.components.secvault.LockOverlay
import ui.components.secvault.MultiSelectPanel
import ui.components.secvault.VaultDetails
import ui.components.secvault.VaultList
import ui.components.secvault.VaultSidebar
import ui.components.secvault.noun
import ui.theme.SvColors
import ui.theme.SvType
import viewmodel.SecVaultScreenModel
import kotlin.time.Duration.Companion.seconds

class SecVaultScreen : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val screenModel = koinScreenModel<SecVaultScreenModel>()
        val state by screenModel.secVaultState.collectAsState()
        val warning by screenModel.warning.collectAsState()
        val selection by screenModel.selectedCredential.collectAsState()
        val menu by screenModel.selectedMenuItem.collectAsState()
        val showDeleted by screenModel.showDeleted.collectAsState()
        val reuse by screenModel.passwordReuse.collectAsState()
        val history by screenModel.history.collectAsState()
        val attachments by screenModel.attachments.collectAsState()
        val checked by screenModel.checked.collectAsState()
        val sshAgent = remember { org.koin.java.KoinJavaComponent.getKoin().get<core.ssh.SshAgentService>() }
        val toaster = rememberToasterState()
        val uiScope = rememberCoroutineScope()
        fun notify(message: String) {
            uiScope.launch { toaster.show(message, type = ToastType.Normal, duration = 4.seconds) }
        }
        val searchFocus = remember { FocusRequester() }
        val autoType = remember { org.koin.java.KoinJavaComponent.getKoin().get<core.autotype.AutoTypeService>() }
        var confirmPurge by remember { mutableStateOf(false) }

        // Reads AppState's key state, so this recomposes when the vault locks (Lock button, Ctrl+L or auto-lock).
        val locked = !screenModel.isMasterPasswordPresent()

        LaunchedEffect(locked) {
            if (locked) screenModel.clearVault() else screenModel.loadCredentials()
        }

        fun openEditor(edit: Boolean) {
            val type = if (edit) FormType.MODIFIATION else FormType.CREATION
            when (menu) {
                DefaultMenuItem.PASSWORDS -> navigator?.push(PasswordMgntScreen(if (edit) selection.password else null, type))
                DefaultMenuItem.CREDIT_CARD -> navigator?.push(CreditCardForm(if (edit) selection.creditCard else null, type))
                DefaultMenuItem.NOTES -> navigator?.push(NoteForm(if (edit) selection.note else null, type))
            }
        }

        /** Opens the editor on a copy of the selected entry; nothing is saved until the user saves. */
        fun openClone() {
            if (showDeleted || checked.isNotEmpty()) return
            when (menu) {
                DefaultMenuItem.PASSWORDS -> selection.password?.takeIf { it.readable }
                    ?.let { navigator?.push(PasswordMgntScreen(core.service.EntryClone.login(it), FormType.CREATION)) }
                DefaultMenuItem.CREDIT_CARD -> selection.creditCard?.takeIf { it.readable }
                    ?.let { navigator?.push(CreditCardForm(core.service.EntryClone.card(it), FormType.CREATION)) }
                DefaultMenuItem.NOTES -> selection.note?.takeIf { it.readable }
                    ?.let { navigator?.push(NoteForm(core.service.EntryClone.note(it), FormType.CREATION)) }
            }
        }

        fun signOut() {
            screenModel.signOut()
            navigator?.replaceAll(LoginScreen())
        }

        LaunchedEffect(locked) {
            if (locked) return@LaunchedEffect
            AppShortcuts.events.collect { shortcut ->
                when (shortcut) {
                    Shortcut.Search -> runCatching { searchFocus.requestFocus() }
                    Shortcut.New -> if (!showDeleted) openEditor(edit = false)
                    Shortcut.Save -> {}
                    Shortcut.Clone -> openClone()
                }
            }
        }

        LaunchedEffect(warning) {
            warning?.let {
                toaster.show(message = it, type = ToastType.Warning, duration = 8.seconds)
                screenModel.clearWarning()
            }
        }

        Box(Modifier.fillMaxSize()) {
            // While locked, the vault isn't composed at all; only the lock screen is.
            if (locked) {
                LockOverlay(screenModel, onSignOut = ::signOut)
            } else Row(Modifier.fillMaxSize()) {
                VaultSidebar(
                    screenModel,
                    onSettings = { navigator?.push(SettingScreen()) },
                    onLock = { screenModel.lock() },
                    onSignOut = ::signOut,
                    onHealth = { navigator?.push(HealthScreen()) }
                )
                VaultList(screenModel, searchFocus, onNew = { openEditor(edit = false) })
                if (checked.size > 1) MultiSelectPanel(
                    screenModel = screenModel,
                    count = checked.size,
                    menu = menu,
                    showDeleted = showDeleted,
                    onDone = ::notify,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) else VaultDetails(
                    selection = selection,
                    menu = menu,
                    showDeleted = showDeleted,
                    reuse = reuse,
                    onFavorite = { selection.getId()?.let(screenModel::favorite) },
                    onEdit = { openEditor(edit = true) },
                    onClone = ::openClone,
                    onDelete = {
                        selection.getId()?.let(screenModel::delete)
                        toaster.show("Moved to Recently deleted", type = ToastType.Normal, duration = 4.seconds)
                    },
                    onRestore = {
                        selection.getId()?.let(screenModel::restore)
                        toaster.show("Restored", type = ToastType.Success, duration = 3.seconds)
                    },
                    onPurge = { confirmPurge = true },
                    history = history,
                    attachments = attachments,
                    onAddAttachment = { selection.getId()?.let { id -> screenModel.addAttachment(id, ::notify) } },
                    onSaveAttachment = { file -> screenModel.saveAttachment(file.id, file.name, ::notify) },
                    onDeleteAttachment = { file -> selection.getId()?.let { id -> screenModel.deleteAttachment(id, file.id) } },
                    onSshAdd = {
                        selection.password?.let { entry ->
                            uiScope.launch { notify(withContext(Dispatchers.IO) { sshAgent.add(entry) }) }
                        }
                    },
                    onSshRemove = {
                        selection.password?.let { entry ->
                            uiScope.launch { notify(withContext(Dispatchers.IO) { sshAgent.remove(entry) }) }
                        }
                    },
                    onRestoreVersion = { versionId ->
                        selection.getId()?.let { screenModel.restoreVersion(it, versionId) }
                        toaster.show("Earlier version restored", type = ToastType.Success, duration = 3.seconds)
                    },
                    onCopied = { label -> toaster.show("$label copied · clears in 30 s", type = ToastType.Success, duration = 3.seconds) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    autoTypeAvailable = autoType.isAvailable,
                    onAutoType = {
                        selection.password?.let { entry ->
                            // Minimizing SecVault gives focus back to the window used before it; type there.
                            Thread {
                                autoType.typeIntoPreviousWindow(entry) {
                                    javax.swing.SwingUtilities.invokeAndWait { WindowControls.minimize() }
                                }.onFailure { error ->
                                    javax.swing.SwingUtilities.invokeLater { WindowControls.bringToFront() }
                                    toaster.show(error.message ?: "Auto-Type failed", type = ToastType.Error, duration = 5.seconds)
                                }
                            }.start()
                        }
                    }
                )
            }

            Toaster(state = toaster, alignment = Alignment.BottomEnd, darkTheme = true, showCloseButton = true, richColors = true)
        }

        if (confirmPurge) {
            SvDialog(
                title = "Delete \"${selection.getTitle()}\" forever?",
                icon = Icons.Default.DeleteForever,
                iconTint = SvColors.danger,
                onDismiss = { confirmPurge = false },
                actions = {
                    SvButton("Cancel", onClick = { confirmPurge = false }, style = SvButtonStyle.Secondary)
                    SvButton("Delete forever", style = SvButtonStyle.Danger, onClick = {
                        confirmPurge = false
                        selection.getId()?.let(screenModel::purge)
                        toaster.show("Deleted forever", type = ToastType.Normal, duration = 3.seconds)
                    })
                }
            ) {
                Text(
                    "This ${menu.noun()} is removed from the database and can't be restored.",
                    style = SvType.body.copy(color = SvColors.textSecondary)
                )
            }
        }

        if (state is UiState.Error) {
            LaunchedEffect(state) {
                toaster.show(message = (state as UiState.Error).message, type = ToastType.Error, duration = 5.seconds)
                screenModel.clearError()
            }
        } else if (state is UiState.Success) {
            LaunchedEffect(state) { screenModel.clearError() }
        }
    }
}
