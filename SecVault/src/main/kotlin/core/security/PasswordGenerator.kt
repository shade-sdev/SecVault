package core.security

import java.security.SecureRandom

/**
 * Generates random passwords with [SecureRandom].
 */
object PasswordGenerator {

    data class Options(
        val length: Int = 20,
        val lowercase: Boolean = true,
        val uppercase: Boolean = true,
        val digits: Boolean = true,
        val symbols: Boolean = true,
        /** Leaves out characters that are easy to confuse: 0 O o 1 l I | */
        val avoidAmbiguous: Boolean = false
    )

    const val MIN_LENGTH = 8
    const val MAX_LENGTH = 64

    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val DIGITS = "0123456789"
    private const val SYMBOLS = "!@#$%^&*()-_=+[]{};:,.?/~"
    private const val AMBIGUOUS = "0Oo1lI|"

    private val random = SecureRandom()

    /**
     * Returns a password containing at least one character from every selected set.
     * If no set is selected, lowercase letters are used.
     */
    fun generate(options: Options = Options()): String {
        val length = options.length.coerceIn(MIN_LENGTH, MAX_LENGTH)

        val sets = buildList {
            if (options.lowercase) add(LOWER)
            if (options.uppercase) add(UPPER)
            if (options.digits) add(DIGITS)
            if (options.symbols) add(SYMBOLS)
        }.ifEmpty { listOf(LOWER) }
            .map { set -> if (options.avoidAmbiguous) set.filterNot { it in AMBIGUOUS } else set }

        val all = sets.joinToString("")
        val chars = MutableList(length) { all[random.nextInt(all.length)] }

        // Guarantee one character from each set, at distinct random positions.
        val positions = (0 until length).shuffled(random).take(sets.size)
        sets.forEachIndexed { i, set -> chars[positions[i]] = set[random.nextInt(set.length)] }

        return chars.joinToString("")
    }

}
