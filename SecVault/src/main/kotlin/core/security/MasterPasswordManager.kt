package core.security

import core.security.MasterPasswordManager.Constants.KEY_ALGORITHM
import core.security.MasterPasswordManager.Constants.LEGACY_ITERATIONS
import core.security.MasterPasswordManager.Constants.SECRET_KEY_ALGORITHM
import core.security.MasterPasswordManager.Constants.TRANSFORMATION
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.*
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Object responsible for managing master passwords, including key derivation, encryption and decryption.
 */
object MasterPasswordManager {

    object Constants {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_ALGORITHM = "PBKDF2WithHmacSHA256"
        const val SECRET_KEY_ALGORITHM = "AES"

        /** Iterations used for new keys (OWASP 2023 recommendation for PBKDF2-HMAC-SHA256). */
        const val DEFAULT_ITERATIONS = 600_000

        /** Iterations used by the legacy key derivation (salt = master password). */
        const val LEGACY_ITERATIONS = 65_536

        /** Known plaintext stored encrypted per user to verify the master password. */
        const val KEY_CHECK_PLAINTEXT = "secvault-key-check-v1"

        const val SALT_LENGTH = 16
        const val KEY_LENGTH_BITS = 256
    }

    /**
     * How the vault key is derived from the master password (and key file, if any).
     *
     * @property iterations PBKDF2 iterations, or Argon2 passes.
     */
    data class KdfParams(
        val algorithm: Algorithm,
        val iterations: Int,
        val memoryKib: Int = 0,
        val parallelism: Int = 1
    ) {
        enum class Algorithm(val id: String) {
            PBKDF2("pbkdf2"), ARGON2ID("argon2id");

            companion object {
                /** Null (vaults before Argon2 support) means PBKDF2. */
                fun fromId(id: String?): Algorithm = entries.firstOrNull { it.id == id } ?: PBKDF2
            }
        }

        val description: String
            get() = when (algorithm) {
                Algorithm.PBKDF2 -> "PBKDF2-HMAC-SHA256, ${"%,d".format(iterations)} iterations"
                Algorithm.ARGON2ID -> "Argon2id, ${memoryKib / 1024} MiB, $iterations passes, $parallelism lanes"
            }

        companion object {
            /**
             * Argon2id with 64 MiB of memory, 3 passes and 4 lanes: KeePassXC's defaults, about half a second on a
             * typical PC. Memory-hard, so guessing passwords on GPUs costs far more than with PBKDF2.
             */
            val DEFAULT = KdfParams(Algorithm.ARGON2ID, iterations = 3, memoryKib = 64 * 1024, parallelism = 4)
        }
    }

    private val secureRandom = SecureRandom()

    /**
     * Encrypts a plain text string using the provided key.
     *
     * @return The encrypted string (IV + ciphertext), encoded in Base64.
     */
    fun encryptString(plainText: String, key: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val iv = ByteArray(12).apply { secureRandom.nextBytes(this) }
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, SECRET_KEY_ALGORITHM), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        return Base64.getEncoder().encodeToString(iv + encrypted)
    }

    /**
     * Decrypts an encrypted string using the provided key.
     *
     * @throws Exception if the key is wrong or the data was tampered with.
     */
    fun decryptString(encryptedText: String, key: ByteArray): String {
        val combined = Base64.getDecoder().decode(encryptedText)
        val iv = combined.copyOf(12)
        val encrypted = combined.copyOfRange(12, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, SECRET_KEY_ALGORITHM), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
    }

    /** Encrypts bytes with AES-256-GCM. Result: 12-byte IV followed by ciphertext and tag. */
    fun encryptBytes(plain: ByteArray, key: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val iv = ByteArray(12).apply { secureRandom.nextBytes(this) }
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, SECRET_KEY_ALGORITHM), GCMParameterSpec(128, iv))
        return iv + cipher.doFinal(plain)
    }

    /** Reverses [encryptBytes]. @throws Exception if the key is wrong or the data was changed. */
    fun decryptBytes(encrypted: ByteArray, key: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, SECRET_KEY_ALGORITHM), GCMParameterSpec(128, encrypted, 0, 12))
        return cipher.doFinal(encrypted, 12, encrypted.size - 12)
    }

    /**
     * Generates a new random salt, Base64 encoded.
     */
    fun generateSalt(): String {
        val salt = ByteArray(Constants.SALT_LENGTH).apply { secureRandom.nextBytes(this) }
        return Base64.getEncoder().encodeToString(salt)
    }

    /**
     * Derives an AES key from the master password and a per-user random salt using PBKDF2-HMAC-SHA256.
     */
    fun deriveKey(masterPassword: CharArray, salt: String, iterations: Int): ByteArray {
        val spec = PBEKeySpec(masterPassword, Base64.getDecoder().decode(salt), iterations, Constants.KEY_LENGTH_BITS)
        try {
            return SecretKeyFactory.getInstance(KEY_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * Derives the vault key with [params]. A key file, if given, is mixed in as Argon2's secret input, so both the
     * master password and the file are needed. Key files are only supported with Argon2id.
     */
    fun deriveKey(
        masterPassword: CharArray,
        keyFile: ByteArray?,
        salt: String,
        params: KdfParams,
        yubiKeyResponse: ByteArray? = null
    ): ByteArray {
        return when (params.algorithm) {
            KdfParams.Algorithm.PBKDF2 -> {
                require(keyFile == null && yubiKeyResponse == null) { "Key files and YubiKeys need an Argon2id vault." }
                deriveKey(masterPassword, salt, params.iterations)
            }

            KdfParams.Algorithm.ARGON2ID -> {
                val password = utf8(masterPassword)
                val secret = secretInput(keyFile, yubiKeyResponse)
                try {
                    val builder = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                        .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                        .withSalt(Base64.getDecoder().decode(salt))
                        .withIterations(params.iterations)
                        .withMemoryAsKB(params.memoryKib)
                        .withParallelism(params.parallelism)
                    if (secret != null) builder.withSecret(secret)
                    val generator = Argon2BytesGenerator().apply { init(builder.build()) }
                    ByteArray(Constants.KEY_LENGTH_BITS / 8).also { generator.generateBytes(password, it) }
                } finally {
                    password.fill(0)
                    secret?.fill(0)
                }
            }
        }
    }

    /**
     * Argon2's secret input. A key file alone gives SHA-256(file), as before YubiKey support; with a YubiKey it is
     * SHA-256(SHA-256(file) || response), or SHA-256(response) without a key file.
     */
    internal fun secretInput(keyFile: ByteArray?, yubiKeyResponse: ByteArray?): ByteArray? {
        if (yubiKeyResponse == null) return keyFile?.let { hashKeyFile(it) }
        val digest = MessageDigest.getInstance("SHA-256")
        keyFile?.let { file -> hashKeyFile(file).also { digest.update(it); it.fill(0) } }
        digest.update(yubiKeyResponse)
        return digest.digest()
    }

    /** SHA-256 of a key file's contents. Any file works as a key file, as in KeePassXC. */
    fun hashKeyFile(contents: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(contents)

    /** 64 random bytes, for a new key file. */
    fun generateKeyFile(): ByteArray = ByteArray(64).apply { secureRandom.nextBytes(this) }

    private fun utf8(chars: CharArray): ByteArray {
        val buffer: ByteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(chars))
        val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
        if (buffer.hasArray()) buffer.array().fill(0)
        return bytes
    }

    /**
     * Legacy key derivation that used the master password as its own salt.
     * Only used to read data written by older versions so it can be re-encrypted.
     */
    fun deriveLegacyKey(masterPassword: CharArray): ByteArray {
        val salt = String(masterPassword).toByteArray(StandardCharsets.UTF_8)
        val spec = PBEKeySpec(masterPassword, salt, LEGACY_ITERATIONS, Constants.KEY_LENGTH_BITS)
        try {
            return SecretKeyFactory.getInstance(KEY_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * Encrypts the known key-check value with the given key.
     */
    fun createKeyCheck(key: ByteArray): String = encryptString(Constants.KEY_CHECK_PLAINTEXT, key)

    /**
     * Returns true if the key decrypts the stored key-check value.
     */
    fun verifyKeyCheck(keyCheck: String, key: ByteArray): Boolean {
        return runCatching { decryptString(keyCheck, key) == Constants.KEY_CHECK_PLAINTEXT }.getOrDefault(false)
    }

}
