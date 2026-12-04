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

    /** The vault locks itself (key wiped from memory) after this long without keyboard or mouse input; 0 = never. */
    @Volatile
    var autoLockMillis: Long = AUTO_LOCK_MILLIS
        private set

    /** Lock when Windows locks, sleeps or hibernates. */
    @Volatile
    var lockOnSessionLock: Boolean = true
        private set

    private val lockListeners = java.util.concurrent.CopyOnWriteArrayList<(unlocked: Boolean) -> Unit>()

    /** Called with true after the vault unlocks and with false after it locks. Listeners must not block. */
    fun addLockListener(listener: (unlocked: Boolean) -> Unit) {
        lockListeners += listener
    }

    private fun notifyLock(unlocked: Boolean) {
        lockListeners.forEach { runCatching { it(unlocked) } }
    }

    companion object {
        const val DEFAULT_AUTO_LOCK_MINUTES = 10
        const val AUTO_LOCK_MILLIS = DEFAULT_AUTO_LOCK_MINUTES * 60 * 1000L
    }

    /**
     * Applies the user's lock settings.
     * @param autoLockMinutes Minutes without input before locking; 0 never locks on idle; null uses the default.
     */
    fun applyLockSettings(autoLockMinutes: Int?, lockOnSessionLock: Boolean) {
        autoLockMillis = (autoLockMinutes ?: DEFAULT_AUTO_LOCK_MINUTES).coerceAtLeast(0) * 60_000L
        this.lockOnSessionLock = lockOnSessionLock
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
        notifyLock(true)
    }

    /**
     * Clears the master password and the derived key from memory.
     */
    fun clearMasterPassword() {
        val wasUnlocked = encryptionKey != null
        masterPassword?.fill('\u0000')
        masterPassword = null
        encryptionKey?.fill(0)
        encryptionKey = null
        if (wasUnlocked) notifyLock(false)
    }

    /**
     * Records keyboard or mouse activity, postponing the auto-lock.
     */
    fun recordActivity() {
        lastActivity = System.currentTimeMillis()
    }

    /**
     * Locks the vault if it has been idle longer than [autoLockMillis].
     * @return True if the vault was locked by this call.
     */
    fun lockIfIdle(now: Long = System.currentTimeMillis()): Boolean {
        if (encryptionKey != null && autoLockMillis > 0 && now - lastActivity > autoLockMillis) {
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

    /** Encrypts bytes (attachments) with the vault key. */
    fun encryptBytes(data: ByteArray): ByteArray = MasterPasswordManager.encryptBytes(data, requireKey())

    /** Decrypts bytes written by [encryptBytes]. */
    fun decryptBytes(data: ByteArray): ByteArray = MasterPasswordManager.decryptBytes(data, requireKey())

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