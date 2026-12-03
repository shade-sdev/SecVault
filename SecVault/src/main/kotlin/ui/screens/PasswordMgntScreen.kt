package ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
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
import core.models.FormType
import core.models.PasswordCategory
import core.models.UiState
import core.models.view.PasswordView
import core.security.PasswordStrength
import core.security.Totp
import core.autotype.AutoTypeSequence
import core.security.SecurityContext
import kotlinx.coroutines.delay
import ui.components.design.*
import ui.components.dialog.PasswordGeneratorDialog
import ui.components.forms.*
import ui.components.secvault.strengthColor
import ui.theme.SvColors
import ui.theme.SvSpace
import ui.theme.SvType
import ui.validators.PasswordFormFieldName
import ui.validators.passwordFormValidator
import ui.validators.toPasswordDto
import viewmodel.PasswordMgntScreenModel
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
        val creating = _formType == FormType.CREATION

        val passwordField = validator.getField(PasswordFormFieldName.PASSWORD)!!
        val categoryField = validator.getField(PasswordFormFieldName.PASSWORD_CATEGORY)!!
        val selectedCategories = categoryField.value.value.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()

        LaunchedEffect(Unit) { if (creating) runCatching { nameFocus.requestFocus() } }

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
                screenModel.savePassword(_password?.id, toPasswordDto(validator, SecurityContext.authenticatedUser!!), _formType)
            }
        }

        EditorScaffold(
            title = if (creating) "New password" else "Edit password",
            subtitle = if (creating) "Saved encrypted in your vault" else _password?.name.orEmpty(),
            icon = Icons.Default.Key,
            saving = saveState is UiState.Loading,
            dirty = validator.isDirty(initial),
            onSave = ::save,
            onClose = { navigator?.pop() }
        ) {
            EditorSection("Item") {
                ValidatorField(validator, PasswordFormFieldName.NAME, "Name", Icons.Default.Label,
                    placeholder = "e.g. Gmail", required = true, focusRequester = nameFocus)
                ValidatorField(validator, PasswordFormFieldName.WEBSITE_URL, "Website", Icons.Default.Language,
                    placeholder = "example.com")
            }

            EditorSection("Sign-in") {
                Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.lg)) {
                    ValidatorField(validator, PasswordFormFieldName.USERNAME, "Username", Icons.Default.Person,
                        modifier = Modifier.weight(1f), helper = "Username or email is required")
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
                    helper = "Empty uses the default. Placeholders: {USERNAME} {EMAIL} {PASSWORD} {TOTP} {TAB} {ENTER} {DELAY 500}"
                )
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
