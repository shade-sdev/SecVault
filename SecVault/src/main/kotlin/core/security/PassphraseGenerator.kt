package core.security

import java.security.SecureRandom
import kotlin.math.log2

/**
 * Generates Diceware-style passphrases from the EFF large word list (7,776 words, about 12.9 bits per word).
 *
 * Word list: Electronic Frontier Foundation, https://www.eff.org/dice, licensed CC BY 3.0.
 */
object PassphraseGenerator {

    data class Options(
        val words: Int = 6,
        val separator: String = "-",
        val capitalize: Boolean = true,
        /** Appends a random digit to one random word. */
        val includeNumber: Boolean = true
    )

    const val MIN_WORDS = 4
    const val MAX_WORDS = 12

    private val random = SecureRandom()

    val wordList: List<String> by lazy {
        val stream = PassphraseGenerator::class.java.classLoader.getResourceAsStream("wordlists/eff_large.txt")
            ?: throw IllegalStateException("Word list resource missing: wordlists/eff_large.txt")
        stream.bufferedReader().useLines { lines -> lines.map { it.trim() }.filter { it.isNotEmpty() }.toList() }
    }

    fun generate(options: Options = Options()): String {
        val count = options.words.coerceIn(MIN_WORDS, MAX_WORDS)
        val words = MutableList(count) { wordList[random.nextInt(wordList.size)] }
        if (options.capitalize) words.replaceAll { w -> w.replaceFirstChar { it.uppercase() } }
        if (options.includeNumber) {
            val i = random.nextInt(count)
            words[i] = words[i] + random.nextInt(10)
        }
        return words.joinToString(options.separator)
    }

    /** Entropy of a passphrase made with [options], in bits. Capitalisation of every word adds nothing. */
    fun entropyBits(options: Options): Double {
        val count = options.words.coerceIn(MIN_WORDS, MAX_WORDS)
        var bits = count * log2(wordList.size.toDouble())
        if (options.includeNumber) bits += log2(10.0) + log2(count.toDouble())
        return bits
    }
}
