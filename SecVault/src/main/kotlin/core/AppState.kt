package core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cafe.adriel.voyager.core.screen.Screen
import core.security.MasterPasswordManager
import core.security.SecurityContext
import ui.screens.LoginScreen
import ui.screens.RegisterScreen

/**
 * AppState class manages the state of the application, including the current user,
 * master password, and the initial screen to display.
 */
class AppState {

    private var userExists by mutableStateOf(false)
    private var masterPassword by mutableStateOf<CharArray?>(null)
    private var encryptionKey by mutableStateOf<ByteArray?>(null)

    @Volatile
    private var lastActivity = System.currentTimeMillis()

    companion object {
        /** The vault locks itself (key wiped from memory) after this long without keyboard or mouse input. */
        const val AUTO_LOCK_MILLIS = 10 * 60 * 1000L
    }

    /**
     * Gets the username of the current user if they exist, otherwise returns "system".
     */
    val userName: String
        get() = SecurityContext.authenticatedUser?.userName.takeIf { userExists } ?: "system"

    /**
     * Sets whether a user exists.
     * @param exists Boolean indicating if a user exists.
     */
    fun userExists(exists: Boolean) {
        userExists = exists
    }

    /**
     * Determines the initial screen to display based on user existence and authentication status.
     * @return The initial screen to display.
     */
    fun initialScreen(): Screen = if (userExists) LoginScreen() else RegisterScreen()

    /**
     * Stores the verified master password and the encryption key derived from it.
     * The key is derived once, so encrypting or decrypting a field does not re-run the key derivation.
     *
     * @param password The verified master password (kept for password-protecting backups).
     * @param key The AES key derived from the master password.
     */
    fun initializeMasterPassword(password: CharArray, key: ByteArray) {
        clearMasterPassword()
        masterPassword = password.copyOf()
        encryptionKey = key.copyOf()
        recordActivity()
    }

    /**
     * Clears the master password and the derived key from memory.
     */
    fun clearMasterPassword() {
        masterPassword?.fill('\u0000')
        masterPassword = null
        encryptionKey?.fill(0)
        encryptionKey = null
    }

    /**
     * Records keyboard or mouse activity, postponing the auto-lock.
     */
    fun recordActivity() {
        lastActivity = System.currentTimeMillis()
    }

    /**
     * Locks the vault if it has been idle longer than [AUTO_LOCK_MILLIS].
     * @return True if the vault was locked by this call.
     */
    fun lockIfIdle(now: Long = System.currentTimeMillis()): Boolean {
        if (encryptionKey != null && now - lastActivity > AUTO_LOCK_MILLIS) {
            clearMasterPassword()
            return true
        }
        return false
    }

    /**
     * Checks if the master password is present.
     * @return True if the master password is present, false otherwise.
     */
    fun isMasterPasswordPresent(): Boolean {
        return encryptionKey != null
    }

    /**
     * Encrypts a string using the key derived from the master password.
     * @param text The string to encrypt.
     * @return The encrypted string, or an empty string for null input.
     */
    fun encryptString(text: String?): String {
        return text?.let { MasterPasswordManager.encryptString(it, requireKey()) } ?: ""
    }

    /**
     * Decrypts a string using the key derived from the master password.
     * @param text The string to decrypt.
     * @return The decrypted string, or an empty string for null input.
     */
    fun decryptPassword(text: String?): String {
        return text?.let { MasterPasswordManager.decryptString(it, requireKey()) } ?: ""
    }

    /**
     * Returns a copy of the master password, used to password-protect exported backups.
     */
    fun fetchMasterPassword(): CharArray? {
        return masterPassword?.copyOf()
    }

    /**
     * HMAC-SHA256 of [data] keyed with the vault key (hex). Lets callers detect changes without storing anything
     * derived from the plain data alone.
     */
    fun fingerprint(data: ByteArray): String {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(requireKey(), "HmacSHA256"))
        return mac.doFinal(data).joinToString("") { "%02x".format(it) }
    }

    private fun requireKey(): ByteArray {
        return encryptionKey ?: throw IllegalStateException("Master password is not set.")
    }

}