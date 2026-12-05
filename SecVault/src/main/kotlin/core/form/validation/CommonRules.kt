package core.form.validation

import core.form.FormField
import java.util.*

/**
 * Contains common validation rules for form fields.
 */
val emailRule: ValidationRule = ValidationRule(
    condition = { email ->
        email.matches(Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$"))
    },
    errorMessage = "Enter a valid email, for example name@example.com"
)

val emailIfNotNullRule: ValidationRule = ValidationRule(
    condition = { email ->
        if (email.isNotEmpty()) {
            emailRule.condition.invoke(email)
        } else {
            true
        }
    },
    errorMessage = "Enter a valid email, for example name@example.com"
)

val urlRule: ValidationRule = ValidationRule(
    condition = { url ->
        url.isEmpty() || url.matches(Regex("^https?://(?:www\\.)?[-a-zA-Z0-9@:%._+~#=]{1,256}\\.[a-zA-Z0-9()]{1,6}\\b[-a-zA-Z0-9()@:%_+.~#?&/=]*$"))
    },
    errorMessage = "Enter a web address, for example https://example.com"
)

val passwordRule: ValidationRule = ValidationRule(
    condition = { password ->
        password.length >= 8 &&
                password.any { it.isDigit() } &&
                password.any { it.isUpperCase() } &&
                password.any { it.isLowerCase() } &&
                password.any { it in "!@#$%^&*()-_=+[]{}|;:'\",.<>?/~`" }
    },
    errorMessage = "Password must be 8+ chars, with a number, symbol, upper & lower case."
)

/** Any card brand: 12-19 digits (spaces and dashes allowed) that pass the Luhn checksum. */
val creditCardRule: ValidationRule = ValidationRule(
    condition = { card -> isValidCardNumber(card) },
    errorMessage = "Check the card number; one of the digits looks wrong"
)

fun isValidCardNumber(input: String): Boolean {
    if (!input.matches(Regex("""^[0-9 -]+$"""))) return false
    val digits = input.filter(Char::isDigit)
    if (digits.length !in 12..19) return false
    val sum = digits.reversed().mapIndexed { i, c ->
        val d = c - '0'
        if (i % 2 == 1) (d * 2).let { if (it > 9) it - 9 else it } else d
    }.sum()
    return sum % 10 == 0
}

val creditCardCvcRule: ValidationRule = ValidationRule(
    condition = { it.matches(Regex("""^[0-9]{3,4}$""")) },
    errorMessage = "CVC is the 3 or 4 digits on the back of the card"
)

/** Optional: empty is allowed. */
val creditCardPinRule: ValidationRule = ValidationRule(
    condition = { it.isEmpty() || it.matches(Regex("""^[0-9]{4,8}$""")) },
    errorMessage = "PIN must be 4 to 8 digits"
)

val creditCardExpiryDateRule: ValidationRule = ValidationRule(
    condition = { card ->
        card.matches(Regex("^(0[1-9]|1[0-2])/([0-9]{2})$"))
    },
    errorMessage = "Use MM/YY, for example 08/27"
)

fun lengthRule(field: String, length: Int): ValidationRule {
    return ValidationRule(
        condition = { it.length >= length },
        errorMessage = "$field must be at least $length characters"
    )
}

fun minMaxRule(field: String, min: Int, max: Int): ValidationRule {
    val errorMessage = when {
        min == max -> "$field must be $max characters"
        else -> "$field must be between $min and $max characters"
    }

    return ValidationRule(
        condition = { it.length in min..max },
        errorMessage = errorMessage
    )
}

fun instanceRule(field: String, type: Class<*>): ValidationRule {
    return ValidationRule(
        condition = {
            val value = when (type) {
                Int::class.javaObjectType -> it.toIntOrNull()
                Double::class.java -> it.toDoubleOrNull()
                Long::class.java -> it.toLongOrNull()
                Boolean::class.java -> it.toBoolean()
                String::class.java -> it
                else -> null
            }
            Objects.nonNull(value) && type.isInstance(value!!)
        },
        errorMessage = "$field must be of type ${type.simpleName}"
    )
}

fun notNullRule(field: String): ValidationRule {
    return ValidationRule(
        condition = { it.isNotEmpty() },
        errorMessage = "$field is required"
    )
}

fun conditionalRule(comparingField: () -> FormField, rules: List<ValidationRule>): ValidationRule {
    return ValidationRule(
        condition = { input ->
            if (comparingField().value.value.isNotEmpty()) {
                true
            } else {
                rules.all { rule -> rule.condition(input) }
            }
        },
        errorMessage = rules.firstOrNull()?.errorMessage ?: "Invalid input"
    )
}
/** Optional TOTP secret or otpauth:// link. */
val totpRule: ValidationRule = ValidationRule(
    condition = { it.isBlank() || core.security.Totp.parse(it) != null },
    errorMessage = "Paste the setup key (letters A–Z and 2–7) or an otpauth:// link"
)

/** Optional Auto-Type sequence; every {PLACEHOLDER} must be known. */
val autoTypeRule: ValidationRule = ValidationRule(
    condition = { it.isBlank() || core.autotype.AutoTypeSequence.parse(it).isSuccess },
    errorMessage = "Unknown placeholder. Use {USERNAME}, {PASSWORD}, {TOTP}, {S:Field name}, {TAB}, {ENTER} or {DELAY 500}"
)

/** Optional expiry date, yyyy-MM-dd. */
val expiresRule: ValidationRule = ValidationRule(
    condition = { it.isBlank() || runCatching { java.time.LocalDate.parse(it.trim()) }.isSuccess },
    errorMessage = "Use the format yyyy-MM-dd, for example 2027-06-30"
)
