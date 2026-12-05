package ui.components.forms.passwordmgnt

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.koinScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import com.dokar.sonner.ToastType
import com.dokar.sonner.Toaster
import com.dokar.sonner.rememberToasterState
import core.models.FormType
import core.models.UiState
import core.models.view.CreditCardView
import core.security.SecurityContext
import kotlinx.coroutines.delay
import repository.user.User
import ui.components.design.SvDropdown
import ui.components.forms.*
import ui.theme.SvSpace
import ui.theme.SvType
import ui.validators.CreditCardFormFieldName
import ui.validators.creditCardFormValidator
import ui.validators.toCreditCardDto
import viewmodel.PasswordMgntScreenModel
import kotlin.time.Duration.Companion.seconds

class CreditCardForm(creditCard: CreditCardView?, formType: FormType) : Screen {

    private val _creditCard = creditCard
    private val _formType = formType

    @Composable
    override fun Content() {
        val screenModel = koinScreenModel<PasswordMgntScreenModel>()
        val validator = remember {
            creditCardFormValidator(_creditCard).also { v ->
                // New cards belong to the signed-in user unless changed.
                val owner = v.getField(CreditCardFormFieldName.CARD_OWNER)!!
                if (owner.value.value.isEmpty()) owner.value.value = SecurityContext.getUserId?.toString().orEmpty()
            }
        }
        val saveState by screenModel.passwordState.collectAsState()
        val navigator = LocalNavigator.current
        val toaster = rememberToasterState()
        val nameFocus = remember { FocusRequester() }
        val users = remember { screenModel.fetchUsers() }
        val creating = _formType == FormType.CREATION
        val ownerField = validator.getField(CreditCardFormFieldName.CARD_OWNER)!!

        LaunchedEffect(Unit) { if (creating) runCatching { nameFocus.requestFocus() } }
        val initial = rememberInitialValues(validator, CreditCardFormFieldName.entries)
        val owner = users.find { it.id.value.toString() == ownerField.value.value }

        fun value(name: CreditCardFormFieldName) = validator.getField(name)?.value?.value.orEmpty()

        fun save() {
            validator.validateAllFields()
            if (validator.isValid() && owner != null) {
                screenModel.saveCreditCard(_creditCard?.id, toCreditCardDto(validator, SecurityContext.authenticatedUser!!, owner), _formType)
            }
        }

        EditorScaffold(
            title = if (creating && _creditCard != null) "Clone card" else if (creating) "New card" else "Edit card",
            subtitle = when {
                creating && _creditCard != null -> "Copy of ${_creditCard.name} · enter the new card's details"
                creating -> "Saved encrypted in your vault"
                else -> _creditCard?.name.orEmpty()
            },
            icon = Icons.Default.CreditCard,
            saving = saveState is UiState.Loading,
            dirty = validator.isDirty(initial),
            onSave = ::save,
            onClose = { navigator?.pop() }
        ) {
            LiveCardPreview(
                name = value(CreditCardFormFieldName.CARD_NAME),
                number = value(CreditCardFormFieldName.CARD_NUMBER),
                owner = owner?.userName.orEmpty(),
                expiry = value(CreditCardFormFieldName.CARD_EXPIRY)
            )

            EditorSection("Card") {
                ValidatorField(validator, CreditCardFormFieldName.CARD_NAME, "Card name", Icons.Default.AccountBalance,
                    placeholder = "e.g. Bank Visa", required = true, focusRequester = nameFocus)
                ValidatorField(validator, CreditCardFormFieldName.CARD_NUMBER, "Card number", Icons.Default.CreditCard,
                    placeholder = "1234 5678 9012 3456", required = true, monospace = true,
                    transform = { input -> input.filter { it.isDigit() || it == ' ' }.take(23) })
                Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.lg)) {
                    ValidatorField(validator, CreditCardFormFieldName.CARD_EXPIRY, "Expiry", Icons.Default.Event,
                        placeholder = "MM/YY", required = true, modifier = Modifier.weight(1f), transform = ::formatExpiry)
                    ValidatorField(validator, CreditCardFormFieldName.CARD_CVC, "CVC", Icons.Default.Password,
                        isPassword = true, required = true, modifier = Modifier.weight(1f),
                        transform = { it.filter(Char::isDigit).take(4) })
                    ValidatorField(validator, CreditCardFormFieldName.CARD_PIN, "PIN", Icons.Default.Dialpad,
                        isPassword = true, modifier = Modifier.weight(1f), helper = "Optional",
                        transform = { it.filter(Char::isDigit).take(8) })
                }
            }

            EditorSection("Details") {
                SvDropdown(
                    label = "Card owner",
                    items = users,
                    selected = owner,
                    onSelect = { user: User ->
                        ownerField.value.value = user.id.value.toString()
                        validator.validateField(CreditCardFormFieldName.CARD_OWNER)
                    },
                    itemLabel = { it.userName },
                    leadingIcon = Icons.Default.Person,
                    error = ownerField.error.value,
                    required = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ValidatorField(validator, CreditCardFormFieldName.CARD_NOTES, "Notes", Icons.AutoMirrored.Filled.Notes,
                    singleLine = false, minLines = 3, placeholder = "Limit, support number, anything else")
            }
        }

        Toaster(state = toaster, alignment = Alignment.BottomEnd, darkTheme = true, showCloseButton = true, richColors = true)

        when (val state = saveState) {
            is UiState.Success -> LaunchedEffect(state) {
                toaster.show(if (creating) "Card added" else "Card updated", type = ToastType.Success, duration = 2.seconds)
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

/** Inserts the slash in MM/YY as you type. */
private fun formatExpiry(input: String): String {
    val digits = input.filter(Char::isDigit).take(4)
    return if (digits.length > 2) digits.substring(0, 2) + "/" + digits.substring(2) else digits
}

@Composable
private fun LiveCardPreview(name: String, number: String, owner: String, expiry: String) {
    val digits = number.filter(Char::isDigit)
    val grouped = digits.padEnd(16, '•').chunked(4).joinToString(" ")

    Column(
        modifier = Modifier
            .width(340.dp)
            .height(200.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(ui.theme.SvBrushes.card)
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
            .padding(SvSpace.xl),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name.ifBlank { "Card name" }, style = SvType.title.copy(color = Color.White), modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.Contactless, null, tint = Color.White.copy(alpha = 0.8f))
        }
        Text(grouped, style = SvType.mono.copy(color = Color.White, fontSize = 18.sp, letterSpacing = 2.sp))
        Row {
            Column(Modifier.weight(1f)) {
                Text("CARD HOLDER", style = SvType.caption.copy(color = Color.White.copy(alpha = 0.6f), fontSize = 9.sp))
                Text(owner.uppercase().ifBlank { "—" }, style = SvType.label.copy(color = Color.White), maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("EXPIRES", style = SvType.caption.copy(color = Color.White.copy(alpha = 0.6f), fontSize = 9.sp))
                Text(expiry.ifBlank { "MM/YY" }, style = SvType.label.copy(color = Color.White))
            }
        }
    }
}
