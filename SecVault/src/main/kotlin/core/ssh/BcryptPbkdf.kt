package core.ssh

import java.math.BigInteger
import java.security.MessageDigest

/**
 * bcrypt_pbkdf as used by OpenSSH to encrypt private keys (OpenBSD `bcrypt_pbkdf.c`).
 */
object BcryptPbkdf {

    private const val BCRYPT_WORDS = 8
    private const val BCRYPT_HASHSIZE = BCRYPT_WORDS * 4
    private val MAGIC = "OxychromaticBlowfishSwatDynamite".toByteArray(Charsets.US_ASCII)

    fun derive(password: ByteArray, salt: ByteArray, keyLength: Int, rounds: Int): ByteArray {
        require(rounds >= 1) { "rounds must be at least 1" }
        require(keyLength in 1..(BCRYPT_HASHSIZE * BCRYPT_HASHSIZE)) { "Unsupported key length $keyLength" }

        val key = ByteArray(keyLength)
        val stride = (keyLength + BCRYPT_HASHSIZE - 1) / BCRYPT_HASHSIZE
        var amount = (keyLength + stride - 1) / stride
        val sha512 = MessageDigest.getInstance("SHA-512")
        val sha2pass = sha512.digest(password)

        var remaining = keyLength
        var count = 1
        while (remaining > 0) {
            sha512.update(salt)
            sha512.update(byteArrayOf((count ushr 24).toByte(), (count ushr 16).toByte(), (count ushr 8).toByte(), count.toByte()))
            var sha2salt = sha512.digest()
            var tmp = hash(sha2pass, sha2salt)
            val out = tmp.copyOf()
            for (r in 1 until rounds) {
                sha2salt = sha512.digest(tmp)
                tmp = hash(sha2pass, sha2salt)
                for (j in out.indices) out[j] = (out[j].toInt() xor tmp[j].toInt()).toByte()
            }

            amount = minOf(amount, remaining)
            var i = 0
            while (i < amount) {
                val dest = i * stride + (count - 1)
                if (dest >= keyLength) break
                key[dest] = out[i]
                i++
            }
            remaining -= i
            count++
        }
        return key
    }

    /** bcrypt_hash: expensive Blowfish key schedule keyed by both inputs, then encrypt the magic string. */
    private fun hash(sha2pass: ByteArray, sha2salt: ByteArray): ByteArray {
        val bf = Blowfish()
        bf.expandState(sha2salt, sha2pass)
        repeat(64) {
            bf.expand0State(sha2salt)
            bf.expand0State(sha2pass)
        }
        val cdata = IntArray(BCRYPT_WORDS)
        var j = 0
        for (i in 0 until BCRYPT_WORDS) {
            cdata[i] = Blowfish.streamToWord(MAGIC, j); j = (j + 4) % MAGIC.size
        }
        repeat(64) { bf.encryptBlocks(cdata) }
        val out = ByteArray(BCRYPT_HASHSIZE)
        for (i in 0 until BCRYPT_WORDS) {
            out[4 * i + 3] = (cdata[i] ushr 24).toByte()
            out[4 * i + 2] = (cdata[i] ushr 16).toByte()
            out[4 * i + 1] = (cdata[i] ushr 8).toByte()
            out[4 * i] = cdata[i].toByte()
        }
        return out
    }
}

/**
 * Blowfish with the extra key-schedule operations bcrypt needs. The initial P-array and S-boxes are the
 * fractional hexadecimal digits of π, computed once.
 */
internal class Blowfish {
    private val p: IntArray = INITIAL.copyOfRange(0, 18)
    private val s: IntArray = INITIAL.copyOfRange(18, 18 + 1024)

    private fun f(x: Int): Int =
        ((s[x ushr 24] + s[0x100 + ((x ushr 16) and 0xff)]) xor s[0x200 + ((x ushr 8) and 0xff)]) + s[0x300 + (x and 0xff)]

    /** Encrypts one block in place: [block] holds left and right halves. */
    fun encipher(block: IntArray, offset: Int = 0) {
        var l = block[offset]
        var r = block[offset + 1]
        l = l xor p[0]
        var i = 1
        while (i <= 16) {
            r = r xor f(l) xor p[i]
            l = l xor f(r) xor p[i + 1]
            i += 2
        }
        block[offset] = r xor p[17]
        block[offset + 1] = l
    }

    fun encryptBlocks(data: IntArray) {
        var i = 0
        while (i < data.size) { encipher(data, i); i += 2 }
    }

    /** Blowfish_expandstate: key the cipher with [key] while mixing in [data] (the salt). */
    fun expandState(data: ByteArray, key: ByteArray) {
        var j = 0
        for (i in 0 until 18) { p[i] = p[i] xor streamToWord(key, j); j = (j + 4) % key.size }
        j = 0
        val block = IntArray(2)
        var i = 0
        while (i < 18) {
            block[0] = block[0] xor streamToWord(data, j); j = (j + 4) % data.size
            block[1] = block[1] xor streamToWord(data, j); j = (j + 4) % data.size
            encipher(block); p[i] = block[0]; p[i + 1] = block[1]; i += 2
        }
        i = 0
        while (i < 1024) {
            block[0] = block[0] xor streamToWord(data, j); j = (j + 4) % data.size
            block[1] = block[1] xor streamToWord(data, j); j = (j + 4) % data.size
            encipher(block); s[i] = block[0]; s[i + 1] = block[1]; i += 2
        }
    }

    /** Blowfish_expand0state: key the cipher with [key] only. */
    fun expand0State(key: ByteArray) {
        var j = 0
        for (i in 0 until 18) { p[i] = p[i] xor streamToWord(key, j); j = (j + 4) % key.size }
        val block = IntArray(2)
        var i = 0
        while (i < 18) { encipher(block); p[i] = block[0]; p[i + 1] = block[1]; i += 2 }
        i = 0
        while (i < 1024) { encipher(block); s[i] = block[0]; s[i + 1] = block[1]; i += 2 }
    }

    companion object {
        /** Big-endian word from 4 bytes of [data] starting at [offset], wrapping around the end. */
        fun streamToWord(data: ByteArray, offset: Int): Int {
            var word = 0
            var j = offset
            repeat(4) {
                word = (word shl 8) or (data[j].toInt() and 0xff)
                j = (j + 1) % data.size
            }
            return word
        }

        /** P-array (18 words) followed by the four S-boxes (4 × 256 words). */
        val INITIAL: IntArray by lazy { piWords(18 + 1024) }

        /** The first [count] 32-bit words of π's fractional part, from π computed in fixed point with Machin's formula. */
        internal fun piWords(count: Int): IntArray {
            val bits = count * 32 + 64
            // π = 16·atan(1/5) − 4·atan(1/239), scaled by 2^bits.
            val pi = arctanInverse(5, bits).shiftLeft(4).subtract(arctanInverse(239, bits).shiftLeft(2))
            val fraction = pi.subtract(BigInteger.valueOf(3).shiftLeft(bits))
            val words = IntArray(count)
            for (i in 0 until count) {
                words[i] = fraction.shiftRight(bits - 32 * (i + 1)).toInt()
            }
            return words
        }

        /** atan(1/x) · 2^bits. */
        private fun arctanInverse(x: Int, bits: Int): BigInteger {
            val x2 = BigInteger.valueOf(x.toLong() * x)
            var power = BigInteger.ONE.shiftLeft(bits).divide(BigInteger.valueOf(x.toLong()))
            var sum = power
            var n = 1L
            var sign = -1
            while (power.signum() != 0) {
                power = power.divide(x2)
                n += 2
                val term = power.divide(BigInteger.valueOf(n))
                sum = if (sign < 0) sum.subtract(term) else sum.add(term)
                sign = -sign
            }
            return sum
        }
    }
}
