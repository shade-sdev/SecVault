package ui.validators

import androidx.compose.runtime.mutableStateOf
import core.form.FormField
import core.form.FormFieldName
import core.form.validation.FormValidator
import core.form.validation.Validator
import core.form.validation.notNullRule

/** @param username Pre-filled username (people often don't know their account name). */
fun loginFormValidator(username: String = System.getProperty("user.name").orEmpty()): FormValidator {
    return FormValidator()
            .addField(
                LoginFormFieldName.USERNAME, FormField(
                    validator = Validator()
                            .addRule(notNullRule(LoginFormFieldName.USERNAME.fieldName)),
                    value = mutableStateOf(username)
                )
            )
            .addField(
                // Optional: an account without an operating system password signs in with it left empty.
                LoginFormFieldName.PASSWORD, FormField(validator = Validator())
            )
            .addField(
                LoginFormFieldName.MASTER_PASSWORD, FormField(
                    validator = Validator()
                            .addRule(notNullRule(LoginFormFieldName.MASTER_PASSWORD.fieldName))
                )
            )
}

enum class LoginFormFieldName(val fieldName: String) : FormFieldName {
    USERNAME("Username"),
    PASSWORD("Password"),
    MASTER_PASSWORD("Master Password"),
}