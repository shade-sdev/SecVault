package core.security

import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Time-based one-time passwords (RFC 6238), compatible with Google Authenticator, Authy, KeePassXC etc.
 *
 * Accepts either a Base32 secret ("JBSW Y3DP EHPK 3PXP") or an `otpauth://totp/...` link as shown in setup QR codes.
 */
object Totp {

    data class Config(
        val secret: ByteArray,
        val digits: Int = 6,
        val period: Int = 30,
        val algorithm: String = "SHA1",
        val issuer: String? = null,
        val account: String? = null,
    ) {
        override fun equals(other: Any?) = other is Config && secret.contentEquals(other.secret) &&
                digits == other.digits && period == other.period && algorithm == other.algorithm
        override fun hashCode() = secret.contentHashCode() * 31 + digits * 7 + period
    }

    /** Parses a secret or otpauth link; null if it isn't valid. */
    fun parse(input: String): Config? {
        val text = input.trim()
        if (text.isEmpty()) return null
        return if (text.startsWith("otpauth://", ignoreCase = true)) parseUri(text) else decodeBase32(text)?.let { Config(it) }
    }

    /** The code for [timeMillis]. */
    fun code(config: Config, timeMillis: Long = System.currentTimeMillis()): String {
        val counter = (timeMillis / 1000) / config.period
        val macName = "Hmac" + config.algorithm.uppercase()
        val mac = Mac.getInstance(macName).apply { init(SecretKeySpec(config.secret, macName)) }
        val hash = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array())
        val offset = hash.last().toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
        var modulo = 1
        repeat(config.digits) { modulo *= 10 }
        return (binary % modulo).toString().padStart(config.digits, '0')
    }

    /** Seconds until the current code changes. */
    fun secondsRemaining(config: Config, timeMillis: Long = System.currentTimeMillis()): Int =
        config.period - ((timeMillis / 1000) % config.period).toInt()

    private fun parseUri(text: String): Config? = runCatching {
        val uri = URI(text)
        if (!uri.host.equals("totp", ignoreCase = true)) return null
        val params = uri.rawQuery.orEmpty().split("&").filter { "=" in it }.associate {
            val (k, v) = it.split("=", limit = 2)
            k.lowercase() to URLDecoder.decode(v, Charsets.UTF_8)
        }
        val secret = decodeBase32(params["secret"] ?: return null) ?: return null
        val label = uri.path.orEmpty().trimStart('/')
        Config(
            secret = secret,
            digits = params["digits"]?.toIntOrNull()?.takeIf { it in 6..8 } ?: 6,
            period = params["period"]?.toIntOrNull()?.takeIf { it in 1..300 } ?: 30,
            algorithm = (params["algorithm"] ?: "SHA1").uppercase().takeIf { it in setOf("SHA1", "SHA256", "SHA512") } ?: return null,
            issuer = params["issuer"] ?: label.substringBefore(':', "").ifBlank { null },
            account = label.substringAfter(':').ifBlank { null },
        )
    }.getOrNull()

    /** RFC 4648 Base32 (case-insensitive, spaces/dashes and padding ignored). */
    fun decodeBase32(input: String): ByteArray? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val clean = input.uppercase().filter { it !in " -=" }
        if (clean.isEmpty() || clean.any { it !in alphabet }) return null
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in clean) {
            buffer = (buffer shl 5) or alphabet.indexOf(c)
            bits += 5
            if (bits >= 8) {
                out.write((buffer shr (bits - 8)) and 0xFF)
                bits -= 8
            }
        }
        return out.toByteArray().takeIf { it.size >= 10 } // shorter secrets are almost certainly typos
    }

}
