package ui.validators

import androidx.compose.runtime.mutableStateOf
import core.form.FormField
import core.form.FormFieldName
import core.form.validation.*


/** @param username Pre-filled username: the operating system account SecVault runs as. */
fun registerFormValidator(username: String = System.getProperty("user.name").orEmpty()): FormValidator {
    return FormValidator()
            .addField(
                RegisterFieldName.USERNAME, FormField(
                    validator = Validator()
                            .addRule(notNullRule(RegisterFieldName.USERNAME.fieldName))
                            .addRule(lengthRule(RegisterFieldName.USERNAME.fieldName, 1)),
                    value = mutableStateOf(username)
                )
            )
            .addField(
                RegisterFieldName.EMAIL, FormField(
                    validator = Validator()
                            .addRule(notNullRule(RegisterFieldName.EMAIL.fieldName))
                            .addRule(lengthRule(RegisterFieldName.EMAIL.fieldName, 1))
                            .addRule(emailRule)
                )
            )
            .addField(
                // The existing operating system password: the OS decides whether it is valid. Optional, because an
                // account without a password signs in with it left empty.
                RegisterFieldName.PASSWORD, FormField(validator = Validator())
            )
}

enum class RegisterFieldName(val fieldName: String) : FormFieldName {
    USERNAME("Username"),
    EMAIL("Email"),
    PASSWORD("Password");
}