package core.security

import core.AppState
import core.bestEffort
import core.models.Result
import core.platform.OsAuth
import kotlinx.coroutines.delay
import org.slf4j.Logger
import repository.password.PasswordRepository
import repository.user.User
import repository.user.UserRepository
import repository.user.projection.UserSummary

/** The user's key derivation settings, or null when the vault has never been unlocked with a salted key. */
fun User.kdfParams(): MasterPasswordManager.KdfParams? {
    val iterations = kdfIterations ?: return null
    return MasterPasswordManager.KdfParams(
        algorithm = MasterPasswordManager.KdfParams.Algorithm.fromId(kdf),
        iterations = iterations,
        memoryKib = kdfMemoryKib ?: 0,
        parallelism = kdfParallelism ?: 1
    )
}

class AuthenticationManager(
    private val userRepository: UserRepository,
    private val passwordRepository: PasswordRepository,
    private val twoFactorAuthenticationService: TwoFactorAuthenticationService,
    private val appState: AppState,
    private val encryptionMigrationService: EncryptionMigrationService,
    private val logger: Logger,
    private val yubiKey: YubiKeyProvider = YkmanYubiKey()
) {

    companion object {
        const val MIN_MASTER_PASSWORD_LENGTH = 8
    }

    init {
        appState.userExists(userRepository.hasUser())
        removeLegacySessionFiles()
    }

    /**
     * The name to pre-fill on the sign-in screen: the account this vault was created with, or the operating
     * system account SecVault runs as when the vault has no account (or several) yet.
     */
    fun suggestedSignInName(): String =
        runCatching { userRepository.findAll().singleOrNull()?.userName }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: OsAuth.currentAccountName()

    /** The operating system account SecVault runs as, pre-filled when creating an account. */
    fun currentAccountName(): String = OsAuth.currentAccountName()

    /**
     * Signs in with the operating system account (Windows, macOS or Linux). Every launch requires this; no session is kept between launches.
     */
    suspend fun login(username: String, password: String): Result<User> {
        delay(200)
        val result = userRepository.findByUsername(username)
        if (result !is Result.Success) {
            return Result.Error("Invalid username or password")
        }

        return when (val auth = OsAuth.authenticate(username, password)) {
            is OsAuth.AuthResult.Success -> {
                SecurityContext.setAuthenticatedUser(result.data)
                Result.Success(result.data)
            }

            is OsAuth.AuthResult.Failure -> Result.Error(auth.message)
        }
    }

    /** What to do with the YubiKey when changing credentials. */
    sealed interface YubiKeyChange {
        data object Keep : YubiKeyChange
        data object Remove : YubiKeyChange
        /** Require the YubiKey's challenge-response in [slot] (1 or 2) from now on. */
        class Use(val slot: Int) : YubiKeyChange
    }

    /** Asks the YubiKey for the response to the vault's challenge, or returns an error message. */
    private fun yubiKeyResponse(slot: Int, challenge: String): kotlin.Result<ByteArray> = runCatching {
        yubiKey.unavailableReason()?.let { throw IllegalStateException(it) }
        yubiKey.challengeResponse(slot, YubiKeyChallenge.decode(challenge))
    }

    /** What to do with the key file when changing credentials. */
    sealed interface KeyFileChange {
        /** Keep using the current key file (or none). */
        data object Keep : KeyFileChange
        /** Stop requiring a key file. */
        data object Remove : KeyFileChange
        /** Require this key file from now on. */
        class Use(val contents: ByteArray) : KeyFileChange
    }

    /**
     * Verifies the master password (and key file, if the vault needs one) and unlocks the vault.
     *
     * - Users with a stored key check are verified against it. Vaults still on PBKDF2 are then moved to Argon2id.
     * - Users from older versions (no salt yet) are verified with the legacy key derivation; their data is then
     *   re-encrypted under an Argon2id key with a new random salt.
     * - Brand-new vaults accept the first master password and store a key check, so later attempts are verified.
     */
    suspend fun setMasterPassword(masterPassword: String, keyFile: ByteArray? = null): Result<Boolean> {
        val userId = SecurityContext.getUserId ?: return Result.Error("No authenticated user.")
        val user = userRepository.findById(userId) ?: return Result.Error("No authenticated user.")
        val password = masterPassword.toCharArray()

        try {
            val salt = user.encryptionSalt
            val keyCheck = user.keyCheck
            val params = user.kdfParams()

            if (salt != null && params != null && keyCheck != null) {
                if (user.keyFileRequired && keyFile == null) {
                    return Result.Error("This vault also needs its key file.")
                }
                if (!user.keyFileRequired && keyFile != null) {
                    return Result.Error("This vault doesn't use a key file. Remove it and try again.")
                }

                val response = user.yubikeyChallenge?.let { challenge ->
                    yubiKeyResponse(user.yubikeySlot ?: 2, challenge).getOrElse {
                        return Result.Error(it.message ?: "The YubiKey didn't answer.")
                    }
                }
                var key = MasterPasswordManager.deriveKey(password, keyFile, salt, params, response)
                response?.fill(0)
                if (!MasterPasswordManager.verifyKeyCheck(keyCheck, key)) {
                    key.fill(0)
                    return Result.Error(
                        when {
                            user.yubikeyChallenge != null -> "Wrong master password, key file or YubiKey"
                            user.keyFileRequired -> "Wrong master password or key file"
                            else -> "Invalid Master Password"
                        }
                    )
                }
                if ((user.vaultFormat ?: 1) < EncryptionMigrationService.CURRENT_FORMAT) {
                    encryptionMigrationService.upgradeFormat(userId, key)
                }
                if (params.algorithm != MasterPasswordManager.KdfParams.Algorithm.ARGON2ID) {
                    key = upgradeKdf(userId, password, key)
                }
                SecurityContext.setAuthenticatedUser(userRepository.findById(userId))
                unlock(password, key)
                key.fill(0)
                return Result.Success(true)
            }

            val legacyKey = MasterPasswordManager.deriveLegacyKey(password)
            when (val sample = passwordRepository.findFirstEncryptedField(userId)) {
                is Result.Error -> return Result.Error(sample.message)
                is Result.Success -> {
                    val encrypted = sample.data
                    if (encrypted != null) {
                        val valid = runCatching { MasterPasswordManager.decryptString(encrypted, legacyKey) }.isSuccess
                        if (!valid) {
                            legacyKey.fill(0)
                            return Result.Error("Invalid Master Password")
                        }
                    }
                }
            }

            val newSalt = MasterPasswordManager.generateSalt()
            val newParams = MasterPasswordManager.KdfParams.DEFAULT
            val newKey = MasterPasswordManager.deriveKey(password, null, newSalt, newParams)

            encryptionMigrationService.migrateLegacy(userId, legacyKey, newKey, newSalt, newParams)
            legacyKey.fill(0)

            SecurityContext.setAuthenticatedUser(userRepository.findById(userId))
            unlock(password, newKey)
            newKey.fill(0)
            return Result.Success(true)
        } catch (e: Exception) {
            appState.clearMasterPassword()
            logger.error(e.message, e)
            return Result.Error("Failed to unlock vault: ${e.message}")
        } finally {
            password.fill('\u0000')
        }
    }

    /**
     * Changes the master password and/or key file: verifies the current ones, then re-encrypts the whole vault
     * under a new Argon2id key with a new random salt. Everything happens in one transaction.
     *
     * @param newPassword The new master password, or null to keep the current one.
     */
    suspend fun changeCredentials(
        currentPassword: String,
        currentKeyFile: ByteArray?,
        newPassword: String?,
        keyFileChange: KeyFileChange,
        yubiKeyChange: YubiKeyChange = YubiKeyChange.Keep
    ): Result<String> {
        val userId = SecurityContext.getUserId ?: return Result.Error("No authenticated user.")
        val user = userRepository.findById(userId) ?: return Result.Error("No authenticated user.")
        val salt = user.encryptionSalt
        val params = user.kdfParams()
        val keyCheck = user.keyCheck

        if (salt == null || params == null || keyCheck == null) {
            return Result.Error("Unlock the vault with your master password once before changing it.")
        }
        if (newPassword != null) {
            if (newPassword.length < MIN_MASTER_PASSWORD_LENGTH) {
                return Result.Error("The new master password must be at least $MIN_MASTER_PASSWORD_LENGTH characters.")
            }
            if (newPassword == currentPassword) {
                return Result.Error("The new master password is the same as the current one.")
            }
        }
        if (user.keyFileRequired && currentKeyFile == null) {
            return Result.Error("Choose your current key file.")
        }

        val newKeyFile: ByteArray? = when (keyFileChange) {
            KeyFileChange.Keep -> if (user.keyFileRequired) currentKeyFile else null
            KeyFileChange.Remove -> null
            is KeyFileChange.Use -> keyFileChange.contents
        }
        if (newPassword == null && keyFileChange == KeyFileChange.Keep && yubiKeyChange == YubiKeyChange.Keep) {
            return Result.Error("Nothing to change.")
        }
        if (yubiKeyChange == YubiKeyChange.Remove && user.yubikeyChallenge == null) {
            return Result.Error("This vault doesn't use a YubiKey.")
        }

        val currentBinding = user.yubikeyChallenge?.let { YubiKeyBinding(user.yubikeySlot ?: 2, it) }
        val currentResponse = currentBinding?.let { b ->
            yubiKeyResponse(b.slot, b.challenge).getOrElse { return Result.Error(it.message ?: "The YubiKey didn't answer.") }
        }
        val (newBinding, newResponse) = when (yubiKeyChange) {
            YubiKeyChange.Keep -> currentBinding to currentResponse?.copyOf()
            YubiKeyChange.Remove -> null to null
            is YubiKeyChange.Use -> {
                val binding = YubiKeyBinding(yubiKeyChange.slot, YubiKeyChallenge.newChallenge())
                val response = yubiKeyResponse(binding.slot, binding.challenge).getOrElse {
                    currentResponse?.fill(0)
                    return Result.Error(it.message ?: "The YubiKey didn't answer.")
                }
                binding to response
            }
        }

        val current = currentPassword.toCharArray()
        val next = (newPassword ?: currentPassword).toCharArray()
        val oldKey = MasterPasswordManager.deriveKey(current, currentKeyFile.takeIf { user.keyFileRequired }, salt, params, currentResponse)
        currentResponse?.fill(0)
        try {
            if (!MasterPasswordManager.verifyKeyCheck(keyCheck, oldKey)) {
                newResponse?.fill(0)
                return Result.Error(
                    when {
                        currentBinding != null -> "The current master password, key file or YubiKey is wrong."
                        user.keyFileRequired -> "The current master password or key file is wrong."
                        else -> "The current master password is wrong."
                    }
                )
            }

            val newSalt = MasterPasswordManager.generateSalt()
            val newParams = MasterPasswordManager.KdfParams.DEFAULT
            val newKey = MasterPasswordManager.deriveKey(next, newKeyFile, newSalt, newParams, newResponse)
            newResponse?.fill(0)

            val skipped = encryptionMigrationService.reKey(userId, oldKey, newKey, newSalt, newParams, newKeyFile != null, newBinding)
            SecurityContext.setAuthenticatedUser(userRepository.findById(userId))
            unlock(next, newKey)
            newKey.fill(0)

            val what = when {
                yubiKeyChange is YubiKeyChange.Use ->
                    "YubiKey set (slot ${yubiKeyChange.slot}). Program a second YubiKey with the same secret as a backup: without one the vault can't be opened."
                yubiKeyChange == YubiKeyChange.Remove -> "YubiKey removed. Unlocking no longer needs it."
                newPassword != null && keyFileChange is KeyFileChange.Use -> "Master password and key file changed."
                newPassword != null && keyFileChange == KeyFileChange.Remove -> "Master password changed and key file removed."
                newPassword != null -> "Master password changed."
                keyFileChange is KeyFileChange.Use -> "Key file set. Keep a backup of it: without it the vault can't be opened."
                else -> "Key file removed."
            }
            return Result.Success(
                if (skipped == 0) what else "$what $skipped unreadable value(s) were left as they were."
            )
        } catch (e: Exception) {
            logger.error(e.message, e)
            return Result.Error("Could not change the vault credentials: ${e.message}")
        } finally {
            oldKey.fill(0)
            current.fill('\u0000')
            next.fill('\u0000')
        }
    }

    /** Changes only the master password. */
    suspend fun changeMasterPassword(currentPassword: String, newPassword: String, currentKeyFile: ByteArray? = null): Result<String> =
        changeCredentials(currentPassword, currentKeyFile, newPassword, KeyFileChange.Keep)

    /** The current user's key derivation, or null before the vault was first unlocked. */
    fun kdfDescription(): String? = SecurityContext.getUserId?.let { userRepository.findById(it) }?.kdfParams()?.description

    /** The YubiKey slot the current vault needs, or null when it doesn't use one. */
    fun yubiKeySlot(): Int? = SecurityContext.getUserId?.let { userRepository.findById(it) }
        ?.let { user -> user.yubikeyChallenge?.let { user.yubikeySlot ?: 2 } }

    /** Why the YubiKey can't be used on this computer, or null when it can. */
    fun yubiKeyUnavailableReason(): String? = yubiKey.unavailableReason()

    /** True if the current user's vault needs a key file to unlock. */
    fun keyFileRequired(): Boolean = SecurityContext.getUserId?.let { userRepository.findById(it) }?.keyFileRequired ?: false

    /**
     * Saves the auto-lock settings and applies them now.
     * @param autoLockMinutes Minutes without input before locking; 0 never locks on idle.
     */
    suspend fun updateLockSettings(autoLockMinutes: Int, lockOnSessionLock: Boolean): Result<Boolean> {
        val userId = SecurityContext.getUserId ?: return Result.Error("No authenticated user.")
        val user = userRepository.findById(userId) ?: return Result.Error("No authenticated user.")
        return when (val result = userRepository.updateUser(user) {
            this.autoLockMinutes = autoLockMinutes
            this.lockOnSessionLock = lockOnSessionLock
        }) {
            is Result.Success -> {
                SecurityContext.setAuthenticatedUser(result.data)
                appState.applyLockSettings(autoLockMinutes, lockOnSessionLock)
                Result.Success(true)
            }
            is Result.Error -> result
        }
    }

    /** Re-encrypts a PBKDF2 vault under an Argon2id key derived from the same password. Returns the new key. */
    private fun upgradeKdf(userId: java.util.UUID, password: CharArray, oldKey: ByteArray): ByteArray {
        val newSalt = MasterPasswordManager.generateSalt()
        val newParams = MasterPasswordManager.KdfParams.DEFAULT
        val newKey = MasterPasswordManager.deriveKey(password, null, newSalt, newParams)
        try {
            val skipped = encryptionMigrationService.reKey(userId, oldKey, newKey, newSalt, newParams, keyFileRequired = false)
            logger.info("Moved the vault to Argon2id ({} unreadable value(s) left unchanged).", skipped)
        } catch (e: Exception) {
            newKey.fill(0)
            throw e
        } finally {
            oldKey.fill(0)
        }
        return newKey
    }

    private fun unlock(password: CharArray, key: ByteArray) {
        val user = SecurityContext.authenticatedUser
        appState.initializeMasterPassword(password, key)
        appState.applyLockSettings(user?.autoLockMinutes, user?.lockOnSessionLock ?: true)
    }

    suspend fun register(username: String, email: String, password: String): Result<UserSummary> {
        delay(200)
        val auth = OsAuth.authenticate(username, password)
        if (auth is OsAuth.AuthResult.Failure) {
            return Result.Error(auth.message)
        }

        return when (val result = userRepository.createUser(
            username,
            email,
            twoFactorAuthenticationService.generateSecretKey().base32Encoded
        )) {
            is Result.Success -> {
                Result.Success(result.data)
            }

            is Result.Error -> result
        }
    }

    fun logout() {
        appState.clearMasterPassword()
        SecurityContext.clearAuthenticatedUser()
    }

    /**
     * Older versions kept a 24-hour sign-in token and its signing key in ~/.secvault. Sessions are no longer kept,
     * so delete them.
     */
    private fun removeLegacySessionFiles() {
        val folder = java.io.File(System.getProperty("user.home"), ".secvault")
        listOf("token", "jwt.key").forEach { name ->
            bestEffort { java.io.File(folder, name).takeIf { it.exists() }?.delete() }
        }
    }

}