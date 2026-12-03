package core.security

import kotlin.math.log2
import kotlin.math.min

/**
 * Rough password strength estimate (0-100) from length, character variety and common weak patterns.
 * It is a guide for the user, not a guarantee.
 */
object PasswordStrength {

    data class Score(val percent: Int, val label: String)

    private val commonPasswords = setOf(
        "password", "123456", "12345678", "123456789", "qwerty", "abc123", "111111", "letmein", "welcome",
        "admin", "iloveyou", "monkey", "dragon", "football", "baseball", "passw0rd", "p@ssw0rd", "secret"
    )

    fun evaluate(password: String): Score {
        if (password.isEmpty()) return Score(0, "None")

        var poolSize = 0
        if (password.any { it.isLowerCase() }) poolSize += 26
        if (password.any { it.isUpperCase() }) poolSize += 26
        if (password.any { it.isDigit() }) poolSize += 10
        if (password.any { !it.isLetterOrDigit() }) poolSize += 33

        // Bits of entropy if characters were random; capped at 100 bits = 100%.
        var bits = password.length * log2(poolSize.coerceAtLeast(1).toDouble())

        val lower = password.lowercase()
        if (lower in commonPasswords) bits = min(bits, 5.0)
        if (password.toSet().size <= 2) bits = min(bits, 10.0)
        if (Regex("""(.)\1{2,}""").containsMatchIn(password)) bits *= 0.8
        if (isSequence(lower)) bits *= 0.6

        val percent = bits.coerceIn(0.0, 100.0).toInt()
        val label = when {
            percent < 30 -> "Very weak"
            percent < 50 -> "Weak"
            percent < 70 -> "Fair"
            percent < 85 -> "Good"
            else -> "Strong"
        }
        return Score(percent, label)
    }

    private fun isSequence(value: String): Boolean {
        if (value.length < 4) return false
        val steps = value.zipWithNext { a, b -> b - a }.distinct()
        return steps.size == 1 && (steps[0] == 1 || steps[0] == -1)
    }

}
