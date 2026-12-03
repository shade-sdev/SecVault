package core.security

import core.security.MasterPasswordManager.Constants.KEY_ALGORITHM
import core.security.MasterPasswordManager.Constants.LEGACY_ITERATIONS
import core.security.MasterPasswordManager.Constants.SECRET_KEY_ALGORITHM
import core.security.MasterPasswordManager.Constants.TRANSFORMATION
import java.nio.charset.StandardCharsets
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
