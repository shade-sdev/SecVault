package ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.koinScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import com.dokar.sonner.ToastType
import com.dokar.sonner.Toaster
import com.dokar.sonner.rememberToasterState
import core.autotype.AutoTypeSequence
import core.bestEffort
import core.models.FormType
import core.models.PasswordCategory
import core.models.UiState
import core.models.view.CustomField
import core.models.view.PasswordView
import core.models.view.SshAgentSettings
import core.security.PasswordStrength
import core.security.SecurityContext
import core.security.Totp
import core.service.CustomFields
import kotlinx.coroutines.delay
import ui.components.design.*
import ui.components.dialog.PasswordGeneratorDialog
import ui.components.forms.*
import ui.components.secvault.EntryIconPicker
import ui.components.secvault.strengthColor
import ui.theme.SvColors
import ui.theme.SvSpace
import ui.theme.SvType
import ui.validators.PasswordFormFieldName
import ui.validators.passwordFormValidator
import ui.validators.toPasswordDto
import viewmodel.PasswordMgntScreenModel
import java.time.LocalDate
import kotlin.time.Duration.Companion.seconds

class PasswordMgntScreen(password: PasswordView?, formType: FormType) : Screen {

    private val _password = password
    private val _formType = formType

    @Composable
    override fun Content() {
        val screenModel = koinScreenModel<PasswordMgntScreenModel>()
        val validator = remember { passwordFormValidator(_password) }
        val saveState by screenModel.passwordState.collectAsState()
        val navigator = LocalNavigator.current
        val toaster = rememberToasterState()
        val nameFocus = remember { FocusRequester() }
        var showGenerator by remember { mutableStateOf(false) }
        val initial = rememberInitialValues(validator, PasswordFormFieldName.entries)
        val initialFields = remember { _password?.customFields.orEmpty() }
        val customFields = remember { mutableStateListOf(*initialFields.toTypedArray()) }
        val creating = _formType == FormType.CREATION
        // Creating from an existing login: a clone (see core.service.EntryClone).
        val cloning = creating && _password != null
        val usernameFocus = remember { FocusRequester() }
        var groupSuggestions by remember { mutableStateOf(emptyList<String>()) }
        var tagSuggestions by remember { mutableStateOf(emptyList<String>()) }
        var attachmentNames by remember { mutableStateOf(emptyList<String>()) }
        val initialSsh = remember { _password?.sshAgent }
        var ssh by remember { mutableStateOf(initialSsh ?: SshAgentSettings()) }
        LaunchedEffect(Unit) {
            val (groups, tags) = screenModel.groupAndTagSuggestions()
            groupSuggestions = groups
            tagSuggestions = tags
            attachmentNames = screenModel.attachmentNames(_password?.id)
        }
        val sshSettings = ssh.takeIf { it.attachment.isNotBlank() }

        val passwordField = validator.getField(PasswordFormFieldName.PASSWORD)!!
        val categoryField = validator.getField(PasswordFormFieldName.PASSWORD_CATEGORY)!!
        val selectedCategories = categoryField.value.value.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()

        LaunchedEffect(Unit) {
            if (cloning) bestEffort { usernameFocus.requestFocus() } else if (creating) bestEffort { nameFocus.requestFocus() }
        }

        fun save() {
            // Accept "example.com" by adding the scheme.
            validator.getField(PasswordFormFieldName.WEBSITE_URL)?.let { website ->
                val value = website.value.value.trim()
                if (value.isNotEmpty() && !value.startsWith("http://") && !value.startsWith("https://")) {
                    website.value.value = "https://$value"
                }
            }
            validator.validateAllFields()
            if (validator.isValid()) {
                val json = CustomFields.toJson(customFields)
                val sshJson = CustomFields.sshToJson(sshSettings)
                screenModel.savePassword(_password?.id, toPasswordDto(validator, SecurityContext.authenticatedUser!!, json, sshJson), _formType)
            }
        }

        EditorScaffold(
            title = if (cloning) "Clone password" else if (creating) "New password" else "Edit password",
            subtitle = when {
                cloning -> "Copy of ${_password.name} · enter this account's username and password"
                creating -> "Saved encrypted in your vault"
                else -> _password?.name.orEmpty()
            },
            icon = Icons.Default.Key,
            saving = saveState is UiState.Loading,
            dirty = validator.isDirty(initial) || customFields.toList() != initialFields || sshSettings != initialSsh,
            onSave = ::save,
            onClose = { navigator?.pop() }
        ) {
            EditorSection("Item") {
                ValidatorField(validator, PasswordFormFieldName.NAME, "Name", Icons.AutoMirrored.Filled.Label,
                    placeholder = "e.g. Gmail", required = true, focusRequester = nameFocus)
                ValidatorField(validator, PasswordFormFieldName.WEBSITE_URL, "Website", Icons.Default.Language,
                    placeholder = "example.com")
            }

            EditorSection("Organize") {
                val groupField = validator.getField(PasswordFormFieldName.GROUP)!!
                val tagsField = validator.getField(PasswordFormFieldName.TAGS)!!
                Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.lg)) {
                    ValidatorField(validator, PasswordFormFieldName.GROUP, "Group", Icons.Default.Folder,
                        modifier = Modifier.weight(1f), placeholder = "e.g. Work/Servers",
                        helper = "Use / for sub-groups. Empty keeps it at the top level.")
                    ValidatorField(validator, PasswordFormFieldName.TAGS, "Tags", Icons.Default.Sell,
                        modifier = Modifier.weight(1f), placeholder = "e.g. finance, 2fa",
                        helper = "Separate tags with commas.")
                }
                if (groupSuggestions.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                        groupSuggestions.forEach { g ->
                            SvChip(g, selected = groupField.value.value.equals(g, ignoreCase = true), icon = Icons.Default.Folder,
                                onClick = { groupField.value.value = g })
                        }
                    }
                }
                val currentTags = core.service.Tags.parse(tagsField.value.value)
                val unusedTags = tagSuggestions.filter { t -> currentTags.none { it.equals(t, ignoreCase = true) } }
                if (unusedTags.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                        unusedTags.forEach { t ->
                            SvChip("#$t", selected = false, onClick = {
                                tagsField.value.value = (currentTags + t).joinToString(", ")
                            })
                        }
                    }
                }
                Text("Icon", style = SvType.label.copy(color = SvColors.textSecondary))
                val iconField = validator.getField(PasswordFormFieldName.ICON)!!
                EntryIconPicker(iconField.value.value) { iconField.value.value = it }
            }

            EditorSection("Sign-in") {
                Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.lg)) {
                    ValidatorField(validator, PasswordFormFieldName.USERNAME, "Username", Icons.Default.Person,
                        modifier = Modifier.weight(1f), helper = "Username or email is required", focusRequester = usernameFocus)
                    ValidatorField(validator, PasswordFormFieldName.EMAIL, "Email", Icons.Default.Email,
                        modifier = Modifier.weight(1f))
                }
                ValidatorField(
                    validator, PasswordFormFieldName.PASSWORD, "Password", Icons.Default.Lock,
                    isPassword = true, required = true,
                    trailing = { SvIconButton(Icons.Default.AutoAwesome, "Generate a strong password", onClick = { showGenerator = true }, size = 30) }
                )
                StrengthMeter(passwordField.value.value)
            }

            EditorSection("Two-factor code (TOTP)") {
                ValidatorField(
                    validator, PasswordFormFieldName.TOTP, "Setup key or otpauth:// link", Icons.Default.QrCode2,
                    placeholder = "JBSW Y3DP EHPK 3PXP", monospace = true, isPassword = true,
                    helper = "From the site's two-factor setup page (\"Can't scan the QR code?\" shows the key)."
                )
                val totp = validator.getField(PasswordFormFieldName.TOTP)!!.value.value
                if (Totp.parse(totp) != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.md)) {
                        Text("Current code", style = SvType.caption.copy(color = SvColors.textMuted))
                        TotpCode(totp, large = false)
                    }
                }
            }

            EditorSection("Auto-Type") {
                ValidatorField(
                    validator, PasswordFormFieldName.AUTO_TYPE, "Sequence", Icons.Default.Keyboard,
                    placeholder = AutoTypeSequence.DEFAULT, monospace = true,
                    helper = "Empty uses the default. Placeholders: {USERNAME} {EMAIL} {PASSWORD} {TOTP} {NOTES} {S:Field name} {TAB} {ENTER} {DELAY 500}"
                )
            }

            EditorSection("Notes") {
                ValidatorField(
                    validator, PasswordFormFieldName.NOTES, "Notes", Icons.AutoMirrored.Filled.Notes,
                    placeholder = "Recovery codes, account numbers, anything else", singleLine = false, minLines = 3
                )
            }

            EditorSection("Expiry") {
                val expiresField = validator.getField(PasswordFormFieldName.EXPIRES)!!
                ValidatorField(
                    validator, PasswordFormFieldName.EXPIRES, "Change by", Icons.Default.Event,
                    placeholder = "yyyy-MM-dd", monospace = true,
                    helper = "Optional. The password health report lists logins past this date."
                )
                Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
                    listOf("Never" to null, "3 months" to 3L, "6 months" to 6L, "1 year" to 12L).forEach { (label, months) ->
                        val value = months?.let { LocalDate.now().plusMonths(it).toString() } ?: ""
                        SvChip(label, selected = expiresField.value.value == value, onClick = {
                            expiresField.value.value = value
                            validator.validateField(PasswordFormFieldName.EXPIRES)
                        })
                    }
                }
            }

            EditorSection("Custom fields") {
                customFields.forEachIndexed { index, field ->
                    Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.md), verticalAlignment = Alignment.Top) {
                        SvTextField(
                            value = field.name,
                            onValueChange = { customFields[index] = field.copy(name = it) },
                            label = "Name",
                            placeholder = "e.g. Security answer",
                            modifier = Modifier.weight(0.4f)
                        )
                        SvTextField(
                            value = field.value,
                            onValueChange = { customFields[index] = field.copy(value = it) },
                            label = "Value",
                            isPassword = field.protected,
                            modifier = Modifier.weight(0.6f)
                        )
                        Column(Modifier.padding(top = 22.dp)) {
                            Row {
                                SvIconButton(
                                    if (field.protected) Icons.Default.Lock else Icons.Default.LockOpen,
                                    if (field.protected) "Hidden until revealed (click to show normally)" else "Shown normally (click to hide)",
                                    onClick = { customFields[index] = field.copy(protected = !field.protected) },
                                    size = 32
                                )
                                SvIconButton(Icons.Default.Close, "Remove field", onClick = { customFields.removeAt(index) }, size = 32)
                            }
                        }
                    }
                }
                SvButton(
                    "Add field", onClick = { customFields.add(CustomField("", "", protected = true)) },
                    style = SvButtonStyle.Secondary, icon = Icons.Default.Add
                )
                Text(
                    "Auto-Type can type a field with {S:Name}.",
                    style = SvType.caption.copy(color = SvColors.textMuted)
                )
            }

            EditorSection("SSH agent") {
                if (attachmentNames.isEmpty()) {
                    Text(
                        if (creating) "Save this login, attach your OpenSSH private key to it, then choose it here."
                        else "Attach an OpenSSH private key to this login (in its details), then choose it here.",
                        style = SvType.caption.copy(color = SvColors.textMuted)
                    )
                } else {
                    Text("Private key", style = SvType.label.copy(color = SvColors.textSecondary))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                        SvChip("None", selected = ssh.attachment.isBlank(), onClick = { ssh = ssh.copy(attachment = "") })
                        attachmentNames.forEach { name ->
                            SvChip(name, selected = ssh.attachment == name, icon = Icons.Default.VpnKey,
                                onClick = { ssh = ssh.copy(attachment = name) })
                        }
                    }
                    if (ssh.attachment.isNotBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                            SvChip("Add when unlocked", ssh.addOnUnlock, onClick = { ssh = ssh.copy(addOnUnlock = !ssh.addOnUnlock) })
                            SvChip("Remove when locked", ssh.removeOnLock, onClick = { ssh = ssh.copy(removeOnLock = !ssh.removeOnLock) })
                            SvChip("Confirm each use", ssh.confirm, onClick = { ssh = ssh.copy(confirm = !ssh.confirm) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.xs), verticalAlignment = Alignment.CenterVertically) {
                            Text("Keep in agent", style = SvType.caption.copy(color = SvColors.textMuted))
                            listOf(0 to "Until removed", 3600 to "1 hour", 8 * 3600 to "8 hours", 24 * 3600 to "1 day").forEach { (secs, label) ->
                                SvChip(label, ssh.lifetimeSeconds == secs, onClick = { ssh = ssh.copy(lifetimeSeconds = secs) })
                            }
                        }
                    }
                }
            }

            EditorSection("Categories") {
                Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
                    PasswordCategory.entries.forEach { category ->
                        val selected = category.name in selectedCategories
                        SvChip(category.value, selected = selected, onClick = {
                            val next = if (selected) selectedCategories - category.name else selectedCategories + category.name
                            categoryField.value.value = next.joinToString(",")
                        })
                    }
                }
            }
        }

        if (showGenerator) {
            PasswordGeneratorDialog(
                onUse = {
                    passwordField.value.value = it
                    validator.validateField(PasswordFormFieldName.PASSWORD)
                    showGenerator = false
                },
                onDismiss = { showGenerator = false }
            )
        }

        Toaster(state = toaster, alignment = Alignment.BottomEnd, darkTheme = true, showCloseButton = true, richColors = true)

        when (val state = saveState) {
            is UiState.Success -> LaunchedEffect(state) {
                toaster.show(if (creating) "Password added" else "Password updated", type = ToastType.Success, duration = 2.seconds)
                delay(400)
                navigator?.pop()
            }

            is UiState.Error -> LaunchedEffect(state) {
                toaster.show(state.message, type = ToastType.Error, duration = 5.seconds)
                screenModel.clearError()
            }

            else -> {}
        }
    }
}

@Composable
fun StrengthMeter(password: String) {
    if (password.isEmpty()) return
    val strength = remember(password) { PasswordStrength.evaluate(password) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.md)) {
        LinearProgressIndicator(
            progress = { strength.percent / 100f },
            color = strengthColor(strength.percent),
            trackColor = SvColors.elevated,
            strokeCap = StrokeCap.Round,
            modifier = Modifier.weight(1f).height(5.dp)
        )
        Text("${strength.label} · ${strength.percent}%", style = SvType.caption.copy(color = strengthColor(strength.percent)))
    }
}
