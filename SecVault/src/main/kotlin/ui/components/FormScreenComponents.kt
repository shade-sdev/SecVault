package ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cafe.adriel.voyager.navigator.Navigator
import core.bestEffort
import core.form.FormFieldName
import core.form.validation.FormValidator
import core.models.UiState
import repository.user.User
import ui.components.design.SvButton
import ui.components.design.SvTextField
import ui.screens.LoginScreen
import ui.screens.RegisterScreen
import ui.theme.*
import ui.validators.LoginFormFieldName
import ui.validators.RegisterFieldName
import ui.validators.loginFormValidator
import ui.validators.registerFormValidator
import viewmodel.LoginScreenModel
import viewmodel.RegisterScreenModel

/**
 * Two-column layout for sign-in screens: brand panel on the left, form on the right.
 */
/** The app icon from the classpath, decoded once. */
private val appIcon by lazy {
    val bytes = checkNotNull(object {}.javaClass.getResourceAsStream("/assets/icon.png")) { "assets/icon.png is missing" }.use { it.readBytes() }
    BitmapPainter(org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap())
}

@Composable
fun AuthLayout(content: @Composable ColumnScope.() -> Unit) {
    Row(Modifier.fillMaxSize().background(SvColors.background)) {
        Column(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight()
                .background(SvColors.sidebar)
                .padding(SvSpace.xxxl),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.md), modifier = Modifier.svEnter(0)) {
                Icon(appIcon, null, tint = Color.Unspecified, modifier = Modifier.size(36.dp).svPopIn(0.6f))
                Text("SecVault", style = SvType.brand.copy(color = SvColors.textPrimary, fontSize = 22.sp))
                Text(core.AppVersion.label, style = SvType.caption.copy(color = SvColors.textMuted))
            }

            Column(verticalArrangement = Arrangement.spacedBy(SvSpace.xl)) {
                Text(
                    "Your passwords, cards and notes, encrypted on this PC.",
                    style = SvType.display.copy(color = SvColors.textPrimary, fontSize = 30.sp, lineHeight = 38.sp),
                    modifier = Modifier.widthIn(max = 420.dp).svEnter(1, offset = 20.dp)
                )
                Feature(Icons.Default.Shield, "${core.platform.Platform.name} sign-in", "Unlock with the account you already use.", Modifier.svEnter(3))
                Feature(Icons.Default.Lock, "End-to-end encrypted", "AES-256 with a key only your master password opens.", Modifier.svEnter(4))
                Feature(Icons.Default.CloudDone, "Encrypted backups", "One password-protected file in your Google Drive.", Modifier.svEnter(5))
            }

            Text("Nothing leaves this device unencrypted.", style = SvType.caption.copy(color = SvColors.textMuted), modifier = Modifier.svEnter(7))
        }

        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.width(380.dp).svEnter(2, offset = 24.dp),
                verticalArrangement = Arrangement.spacedBy(SvSpace.lg),
                content = content
            )
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.md), modifier = modifier) {
        Box(
            Modifier.size(36.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                .background(SvColors.elevated),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = SvColors.highlight, modifier = Modifier.size(20.dp)) }
        Column {
            Text(title, style = SvType.title.copy(color = SvColors.textPrimary, fontSize = 15.sp))
            Text(text, style = SvType.bodySmall.copy(color = SvColors.textSecondary))
        }
    }
}

@Composable
private fun AuthHeader(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
        Text(title, style = SvType.headline.copy(color = SvColors.textPrimary, fontSize = 24.sp))
        Text(subtitle, style = SvType.bodySmall.copy(color = SvColors.textSecondary))
    }
}

@Composable
private fun AuthFooterLink(prefix: String, link: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Text("$prefix ", style = SvType.bodySmall.copy(color = SvColors.textMuted))
        Text(
            link,
            style = SvType.bodySmall.copy(color = SvColors.link),
            modifier = Modifier.clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand)
        )
    }
}

/** Text field bound to a [FormValidator] field: re-validates as you type once an error is showing. */
@Composable
private fun ValidatedField(
    validator: FormValidator,
    name: FormFieldName,
    label: String,
    icon: ImageVector,
    isPassword: Boolean = false,
    helper: String? = null,
    focusRequester: FocusRequester? = null,
    onSubmit: (() -> Unit)? = null,
) {
    val field = validator.getField(name) ?: return
    SvTextField(
        value = field.value.value,
        onValueChange = {
            field.value.value = it
            if (field.error.value != null) validator.validateField(name)
        },
        label = label,
        leadingIcon = icon,
        isPassword = isPassword,
        error = field.error.value,
        helper = helper,
        focusRequester = focusRequester,
        onSubmit = onSubmit,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun LoginScreenContent(
    screenModel: LoginScreenModel,
    navigator: Navigator?,
    loginState: UiState<User>
) {
    val formValidator = remember { loginFormValidator(screenModel.suggestedUsername) }
    val passwordFocus = remember { FocusRequester() }

    fun submit() {
        formValidator.validateAllFields()
        if (formValidator.isValid()) {
            screenModel.login(
                formValidator.getField(LoginFormFieldName.USERNAME)!!.value.value,
                formValidator.getField(LoginFormFieldName.PASSWORD)!!.value.value,
                formValidator.getField(LoginFormFieldName.MASTER_PASSWORD)!!.value.value,
            )
        }
    }

    // The username is pre-filled, so start in the password field.
    LaunchedEffect(Unit) { bestEffort { passwordFocus.requestFocus() } }

    AuthLayout {
        AuthHeader("Welcome back", "Sign in with your ${core.platform.Platform.name} account, then unlock your vault.")
        VaultSwitcher()
        ValidatedField(formValidator, LoginFormFieldName.USERNAME, "${core.platform.Platform.name} username", Icons.Default.Person,
            helper = "Filled in for you: the account this vault belongs to.", onSubmit = ::submit)
        ValidatedField(formValidator, LoginFormFieldName.PASSWORD, "${core.platform.Platform.name} password", Icons.Default.Key,
            isPassword = true, helper = "Leave empty if your ${core.platform.Platform.name} account has no password.",
            focusRequester = passwordFocus, onSubmit = ::submit)
        ValidatedField(formValidator, LoginFormFieldName.MASTER_PASSWORD, "Master password", Icons.Default.Lock,
            isPassword = true, helper = "Encrypts your vault. It is never stored.", onSubmit = ::submit)
        SvButton(
            text = "Unlock vault",
            icon = Icons.Default.LockOpen,
            onClick = ::submit,
            loading = loginState is UiState.Loading,
            modifier = Modifier.fillMaxWidth().height(44.dp)
        )
        AuthFooterLink("New here?", "Create an account") {
            if (navigator?.canPop == true) navigator.pop() else navigator?.push(RegisterScreen())
        }
    }
}

@Composable
fun RegisterScreenContent(
    registerScreenModel: RegisterScreenModel,
    navigator: Navigator?,
    registerState: UiState<*> = UiState.Idle
) {
    val formValidator = remember { registerFormValidator(registerScreenModel.suggestedUsername) }
    val emailFocus = remember { FocusRequester() }

    fun submit() {
        formValidator.validateAllFields()
        if (formValidator.isValid()) {
            registerScreenModel.register(
                formValidator.getField(RegisterFieldName.USERNAME)!!.value.value,
                formValidator.getField(RegisterFieldName.EMAIL)!!.value.value,
                formValidator.getField(RegisterFieldName.PASSWORD)!!.value.value
            )
        }
    }

    // The username is pre-filled, so start in the email field.
    LaunchedEffect(Unit) { bestEffort { emailFocus.requestFocus() } }

    AuthLayout {
        AuthHeader("Create your vault", "Link SecVault to your ${core.platform.Platform.name} account. You'll set a master password when you first sign in.")
        VaultSwitcher()
        ValidatedField(formValidator, RegisterFieldName.USERNAME, "${core.platform.Platform.name} username", Icons.Default.Person,
            helper = "Filled in with the account you're signed in with.", onSubmit = ::submit)
        ValidatedField(formValidator, RegisterFieldName.EMAIL, "Email", Icons.Default.Email,
            helper = "Backups are shared with this address.", focusRequester = emailFocus, onSubmit = ::submit)
        ValidatedField(formValidator, RegisterFieldName.PASSWORD, "${core.platform.Platform.name} password", Icons.Default.Key,
            isPassword = true, helper = "Checked with ${core.platform.Platform.name}, never stored. Leave empty if your account has no password.",
            onSubmit = ::submit)
        SvButton(
            text = "Create account",
            icon = Icons.Default.PersonAdd,
            onClick = ::submit,
            loading = registerState is UiState.Loading,
            modifier = Modifier.fillMaxWidth().height(44.dp)
        )
        AuthFooterLink("Already registered?", "Sign in") {
            if (navigator?.canPop == true) navigator.pop() else navigator?.push(LoginScreen())
        }
    }
}
