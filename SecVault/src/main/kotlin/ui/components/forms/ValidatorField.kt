package ui.components.forms

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import core.form.FormFieldName
import core.form.validation.FormValidator
import ui.components.design.SvTextField

/**
 * [SvTextField] bound to a [FormValidator] field. Errors appear after the first save attempt and clear as you fix them.
 */
@Composable
fun ValidatorField(
    validator: FormValidator,
    name: FormFieldName,
    label: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
    placeholder: String = "",
    helper: String? = null,
    required: Boolean = false,
    isPassword: Boolean = false,
    monospace: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    focusRequester: FocusRequester? = null,
    trailing: (@Composable () -> Unit)? = null,
    transform: (String) -> String = { it },
) {
    val field = validator.getField(name) ?: return
    SvTextField(
        value = field.value.value,
        onValueChange = {
            field.value.value = transform(it)
            if (field.error.value != null) validator.validateField(name)
        },
        label = label,
        leadingIcon = icon,
        placeholder = placeholder,
        helper = helper,
        required = required,
        isPassword = isPassword,
        monospace = monospace,
        singleLine = singleLine,
        minLines = minLines,
        error = field.error.value,
        focusRequester = focusRequester,
        trailing = trailing,
        modifier = modifier
    )
}

/** Remembers the field values a form opened with, to tell whether anything changed. */
@Composable
fun rememberInitialValues(validator: FormValidator, names: List<FormFieldName>): Map<FormFieldName, String> =
    remember { names.associateWith { validator.getField(it)?.value?.value.orEmpty() } }

fun FormValidator.isDirty(initial: Map<FormFieldName, String>): Boolean =
    initial.any { (name, value) -> getField(name)?.value?.value.orEmpty() != value }
