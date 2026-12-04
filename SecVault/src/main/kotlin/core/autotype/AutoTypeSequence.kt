package core.autotype

import core.models.view.PasswordView
import core.security.Totp

/**
 * An Auto-Type sequence, KeePass style: literal text plus placeholders in braces.
 *
 * Fields: {USERNAME} (falls back to the email when empty), {EMAIL}, {PASSWORD}, {TOTP}, {URL}, {TITLE}, {NOTES},
 * and custom fields as {S:Name}.
 * Keys: {TAB}, {ENTER}, {SPACE}, {BACKSPACE}, {ESC}, {UP}, {DOWN}, {LEFT}, {RIGHT}; add a count to repeat ({TAB 2}).
 * {DELAY 500} waits 500 ms. Literal braces are written {{} and {}}.
 */
object AutoTypeSequence {

    const val DEFAULT = "{USERNAME}{TAB}{PASSWORD}{ENTER}"

    enum class Field { USERNAME, EMAIL, PASSWORD, TOTP, URL, TITLE, NOTES }
    enum class Key { TAB, ENTER, SPACE, BACKSPACE, ESC, UP, DOWN, LEFT, RIGHT }

    sealed class Step {
        data class Text(val text: String) : Step()
        data class Value(val field: Field) : Step()
        /** A custom field, by name (case-insensitive). */
        data class Custom(val name: String) : Step()
        data class Press(val key: Key, val times: Int = 1) : Step()
        data class Delay(val millis: Long) : Step()
    }

    fun parse(sequence: String): Result<List<Step>> = runCatching {
        val steps = mutableListOf<Step>()
        val text = StringBuilder()
        fun flush() {
            if (text.isNotEmpty()) steps += Step.Text(text.toString()).also { text.clear() }
        }

        var i = 0
        while (i < sequence.length) {
            val c = sequence[i]
            if (c != '{') {
                text.append(c); i++; continue
            }
            // {{} and {}} are literal braces.
            if (sequence.startsWith("{{}", i)) { text.append('{'); i += 3; continue }
            if (sequence.startsWith("{}}", i)) { text.append('}'); i += 3; continue }

            val end = sequence.indexOf('}', i)
            require(end > i) { "Unclosed placeholder at position ${i + 1}" }
            val token = sequence.substring(i + 1, end).trim()
            if (token.startsWith("S:", ignoreCase = true)) {
                val fieldName = token.substring(2).trim()
                require(fieldName.isNotEmpty()) { "{S:} needs a custom field name" }
                flush()
                steps += Step.Custom(fieldName)
                i = end + 1
                continue
            }
            val name = token.substringBefore(' ').uppercase()
            val arg = token.substringAfter(' ', "").trim()
            flush()

            steps += when {
                name == "DELAY" -> Step.Delay(arg.toLongOrNull()?.coerceIn(0, 10_000) ?: error("{DELAY} needs milliseconds"))
                Field.entries.any { it.name == name } -> {
                    require(arg.isEmpty()) { "{$name} takes no argument" }
                    Step.Value(Field.valueOf(name))
                }
                name == "RETURN" -> Step.Press(Key.ENTER, arg.toIntOrNull()?.coerceIn(1, 50) ?: 1)
                Key.entries.any { it.name == name } -> Step.Press(Key.valueOf(name), arg.toIntOrNull()?.coerceIn(1, 50) ?: 1)
                else -> error("Unknown placeholder {$token}")
            }
            i = end + 1
        }
        flush()
        steps
    }

    /** The value a field placeholder types for [entry]. */
    fun valueOf(field: Field, entry: PasswordView, now: Long = System.currentTimeMillis()): String = when (field) {
        Field.USERNAME -> entry.username.ifBlank { entry.email }
        Field.EMAIL -> entry.email
        Field.PASSWORD -> entry.password
        Field.TOTP -> Totp.parse(entry.totp)?.let { Totp.code(it, now) }.orEmpty()
        Field.URL -> entry.website
        Field.TITLE -> entry.name
        Field.NOTES -> entry.notes
    }

    /** The value of the custom field [name] on [entry], or "" if it has none. */
    fun customValue(name: String, entry: PasswordView): String =
        entry.customFields.firstOrNull { it.name.equals(name, ignoreCase = true) }?.value.orEmpty()

    /** The sequence to use for [entry]: its own, or the default. */
    fun sequenceFor(entry: PasswordView): String = entry.autoType.ifBlank { DEFAULT }

}
