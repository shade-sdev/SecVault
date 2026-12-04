package core.ssh

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * An OpenSSH private key ("-----BEGIN OPENSSH PRIVATE KEY-----", the ssh-keygen default), decoded into what the SSH
 * agent protocol needs.
 *
 * @property type Key type, e.g. "ssh-ed25519".
 * @property publicBlob Public key in SSH wire format (used to remove the key from the agent).
 * @property agentKey The key type, private fields and comment, exactly as SSH2_AGENTC_ADD_IDENTITY expects them.
 */
class OpenSshKey(val type: String, val publicBlob: ByteArray, val comment: String, internal val agentKey: ByteArray) {

    /** "SHA256:…" fingerprint, as ssh-keygen -l shows it. */
    val fingerprint: String
        get() = "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(publicBlob))

    fun wipe() = agentKey.fill(0)

    class PassphraseRequired : IllegalArgumentException("This SSH key is protected with a passphrase.")

    companion object {
        private const val BEGIN = "-----BEGIN OPENSSH PRIVATE KEY-----"
        private const val END = "-----END OPENSSH PRIVATE KEY-----"
        private val MAGIC = "openssh-key-v1\u0000".toByteArray(Charsets.US_ASCII)

        /** Number of fields after the key type in the private section, for each supported type. */
        private fun privateFieldCount(type: String): Int? = when {
            type == "ssh-ed25519" -> 2
            type == "ssh-rsa" -> 6
            type == "ssh-dss" -> 5
            type.startsWith("ecdsa-sha2-") -> 3
            else -> null
        }

        fun looksLikeOpenSshKey(text: String): Boolean = BEGIN in text

        /**
         * Parses an OpenSSH private key file.
         *
         * @param passphrase Needed when the key is encrypted; the login's password is tried by callers.
         * @throws PassphraseRequired when the key is encrypted and no (or a wrong) passphrase was given.
         * @throws IllegalArgumentException for other formats or damaged keys.
         */
        fun parse(fileText: String, passphrase: String? = null): OpenSshKey {
            val start = fileText.indexOf(BEGIN)
            val end = fileText.indexOf(END)
            require(start >= 0 && end > start) {
                if ("BEGIN RSA PRIVATE KEY" in fileText || "BEGIN PRIVATE KEY" in fileText || "BEGIN EC PRIVATE KEY" in fileText)
                    "This key is in PEM format. Convert it with: ssh-keygen -p -o -f <keyfile>"
                else "Not an OpenSSH private key."
            }
            val body = fileText.substring(start + BEGIN.length, end).filterNot { it.isWhitespace() }
            val data = Base64.getDecoder().decode(body)
            require(data.size > MAGIC.size && data.copyOf(MAGIC.size).contentEquals(MAGIC)) { "Not an OpenSSH private key." }

            val reader = SshReader(ByteBuffer.wrap(data, MAGIC.size, data.size - MAGIC.size))
            val cipherName = reader.string().toString(Charsets.US_ASCII)
            val kdfName = reader.string().toString(Charsets.US_ASCII)
            val kdfOptions = reader.string()
            val keyCount = reader.uint32()
            require(keyCount == 1) { "Files with $keyCount keys aren't supported." }
            val publicBlob = reader.string()
            var private = reader.string()

            if (cipherName != "none") {
                if (passphrase.isNullOrEmpty()) throw PassphraseRequired()
                require(kdfName == "bcrypt") { "Unsupported key derivation: $kdfName" }
                private = decrypt(cipherName, kdfOptions, passphrase, private)
            }

            val section = SshReader(ByteBuffer.wrap(private))
            val check1 = section.uint32()
            val check2 = section.uint32()
            if (check1 != check2) {
                if (cipherName != "none") throw PassphraseRequired()
                throw IllegalArgumentException("The key is damaged.")
            }

            val keyStart = section.position()
            val type = section.string().toString(Charsets.US_ASCII)
            val fields = privateFieldCount(type) ?: throw IllegalArgumentException("Key type $type isn't supported by the SSH agent integration.")
            repeat(fields) { section.string() }
            val comment = section.string().toString(Charsets.UTF_8)
            val keyEnd = section.position()
            val agentKey = private.copyOfRange(keyStart, keyEnd)
            private.fill(0)
            return OpenSshKey(type, publicBlob, comment, agentKey)
        }

        private fun decrypt(cipherName: String, kdfOptions: ByteArray, passphrase: String, encrypted: ByteArray): ByteArray {
            val options = SshReader(ByteBuffer.wrap(kdfOptions))
            val salt = options.string()
            val rounds = options.uint32()

            val (transformation, keyLength, ivLength) = when (cipherName) {
                "aes256-ctr" -> Triple("AES/CTR/NoPadding", 32, 16)
                "aes192-ctr" -> Triple("AES/CTR/NoPadding", 24, 16)
                "aes128-ctr" -> Triple("AES/CTR/NoPadding", 16, 16)
                "aes256-cbc" -> Triple("AES/CBC/NoPadding", 32, 16)
                "aes128-cbc" -> Triple("AES/CBC/NoPadding", 16, 16)
                "aes256-gcm@openssh.com", "aes128-gcm@openssh.com", "chacha20-poly1305@openssh.com" ->
                    throw IllegalArgumentException("Keys encrypted with $cipherName aren't supported. Re-encrypt with: ssh-keygen -p -Z aes256-ctr -f <keyfile>")
                else -> throw IllegalArgumentException("Unsupported key cipher: $cipherName")
            }
            val password = passphrase.toByteArray(Charsets.UTF_8)
            val derived = BcryptPbkdf.derive(password, salt, keyLength + ivLength, rounds)
            password.fill(0)
            try {
                val key = SecretKeySpec(derived, 0, keyLength, "AES")
                val cipher = Cipher.getInstance(transformation)
                cipher.init(Cipher.DECRYPT_MODE, key, IvParameterSpec(derived, keyLength, ivLength))
                return cipher.doFinal(encrypted)
            } finally {
                derived.fill(0)
            }
        }
    }
}

/** Reads SSH wire-format values (RFC 4251). */
internal class SshReader(private val buffer: ByteBuffer) {
    fun uint32(): Int {
        require(buffer.remaining() >= 4) { "The key is damaged." }
        return buffer.int
    }

    fun string(): ByteArray {
        val length = uint32()
        require(length >= 0 && length <= buffer.remaining()) { "The key is damaged." }
        return ByteArray(length).also { buffer.get(it) }
    }

    fun position(): Int = buffer.position()
}

/** Writes SSH wire-format values. */
internal class SshWriter {
    private val out = ByteArrayOutputStream()
    fun byte(value: Int) = apply { out.write(value) }
    fun uint32(value: Int) = apply {
        out.write(value ushr 24); out.write(value ushr 16); out.write(value ushr 8); out.write(value)
    }
    fun string(value: ByteArray) = apply { uint32(value.size); out.write(value) }
    fun raw(value: ByteArray) = apply { out.write(value) }
    fun bytes(): ByteArray = out.toByteArray()
}
