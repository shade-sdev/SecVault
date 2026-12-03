package ui.validators

import androidx.compose.runtime.mutableStateOf
import core.form.FormField
import core.form.FormFieldName
import core.form.validation.*
import core.models.dto.CreditCardDto
import core.models.view.CreditCardView
import repository.user.User

fun creditCardFormValidator(creditCard: CreditCardView?): FormValidator {
    return FormValidator()
            .addField(
                CreditCardFormFieldName.CARD_NAME, FormField(
                    validator = Validator().addRule(notNullRule(CreditCardFormFieldName.CARD_NAME.fieldName)),
                    value = mutableStateOf(creditCard?.name ?: "")
                )
            )
            .addField(
                CreditCardFormFieldName.CARD_OWNER, FormField(
                    validator = Validator().addRule(notNullRule(CreditCardFormFieldName.CARD_OWNER.fieldName)),
                    value = mutableStateOf(creditCard?.ownerId?.toString() ?: "")
                )
            )
            .addField(
                CreditCardFormFieldName.CARD_NUMBER, FormField(
                    validator = Validator().addRule(notNullRule(CreditCardFormFieldName.CARD_NUMBER.fieldName))
                            .addRule(creditCardRule),
                    value = mutableStateOf(creditCard?.number ?: "")
                )
            )
            .addField(
                CreditCardFormFieldName.CARD_PIN, FormField(
                    validator = Validator().addRule(creditCardPinRule),
                    value = mutableStateOf(creditCard?.pin ?: "")
                )
            )
            .addField(
                CreditCardFormFieldName.CARD_CVC, FormField(
                    validator = Validator().addRule(notNullRule(CreditCardFormFieldName.CARD_CVC.fieldName))
                            .addRule(creditCardCvcRule),
                    value = mutableStateOf(creditCard?.cvc ?: "")
                )
            )
            .addField(
                CreditCardFormFieldName.CARD_EXPIRY, FormField(
                    validator = Validator().addRule(notNullRule(CreditCardFormFieldName.CARD_EXPIRY.fieldName))
                            .addRule(creditCardExpiryDateRule),
                    value = mutableStateOf(creditCard?.expiryDate ?: "")
                )
            )
            .addField(
                CreditCardFormFieldName.CARD_NOTES, FormField(
                    validator = Validator(),
                    value = mutableStateOf(creditCard?.notes ?: "")
                )
            )
}

fun toCreditCardDto(formValidator: FormValidator, user: User, owner: User): CreditCardDto {
    return CreditCardDto(
        user,
        formValidator.getField(CreditCardFormFieldName.CARD_NAME)?.value?.value!!,
        owner,
        formValidator.getField(CreditCardFormFieldName.CARD_NUMBER)?.value?.value!!.filter(Char::isDigit),
        formValidator.getField(CreditCardFormFieldName.CARD_CVC)?.value?.value!!,
        formValidator.getField(CreditCardFormFieldName.CARD_PIN)?.value?.value?.takeIf { it.isNotEmpty() },
        formValidator.getField(CreditCardFormFieldName.CARD_EXPIRY)?.value?.value!!,
        formValidator.getField(CreditCardFormFieldName.CARD_NOTES)?.value?.value,
    )
}

enum class CreditCardFormFieldName(val fieldName: String) : FormFieldName {
    CARD_NAME("Card name"),
    CARD_OWNER("Card Owner"),
    CARD_NUMBER("Card number"),
    CARD_PIN("PIN"),
    CARD_CVC("CVC"),
    CARD_EXPIRY("Expiry Date"),
    CARD_NOTES("Notes")
}