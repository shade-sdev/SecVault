package core.security

import core.AppState
import core.models.Result
import core.windows.WindowsAuth
import kotlinx.coroutines.delay
import org.slf4j.Logger
import repository.password.PasswordRepository
import repository.user.User
import repository.user.UserRepository
import repository.user.projection.UserSummary

class AuthenticationManager(
    private val userRepository: UserRepository,
    private val passwordRepository: PasswordRepository,
    private val twoFactorAuthenticationService: TwoFactorAuthenticationService,
    private val appState: AppState,
    private val encryptionMigrationService: EncryptionMigrationService,
    private val logger: Logger
) {

    companion object {
        const val MIN_MASTER_PASSWORD_LENGTH = 8
    }

    init {
        appState.userExists(userRepository.hasUser())
        removeLegacySessionFiles()
    }

    /**
     * Signs in with Windows credentials. Every launch requires this; no session is kept between launches.
     */
    suspend fun login(username: String, password: String): Result<User> {
        delay(200)
        val result = userRepository.findByUsername(username)
        if (result !is Result.Success) {
            return Result.Error("Invalid username or password")
        }

        return when (val auth = WindowsAuth.authenticate(username, password)) {
            is WindowsAuth.AuthResult.Success -> {
                SecurityContext.setAuthenticatedUser(result.data)
                Result.Success(result.data)
            }

            is WindowsAuth.AuthResult.Failure -> Result.Error(auth.message)
        }
    }

    /**
     * Verifies the master password and unlocks the vault.
     *
     * - Users with a stored key check are verified against it.
     * - Users from older versions (no salt yet) are verified with the legacy key derivation; their data is then
     *   re-encrypted under a key derived with a new random salt.
     * - Brand-new vaults accept the first master password and store a key check, so later attempts are verified.
     */
    suspend fun setMasterPassword(masterPassword: String): Result<Boolean> {
        val userId = SecurityContext.getUserId ?: return Result.Error("No authenticated user.")
        val user = userRepository.findById(userId) ?: return Result.Error("No authenticated user.")
        val password = masterPassword.toCharArray()

        try {
            val salt = user.encryptionSalt
            val iterations = user.kdfIterations
            val keyCheck = user.keyCheck

            if (salt != null && iterations != null && keyCheck != null) {
                val key = MasterPasswordManager.deriveKey(password, salt, iterations)
                if (!MasterPasswordManager.verifyKeyCheck(keyCheck, key)) {
                    key.fill(0)
                    return Result.Error("Invalid Master Password")
                }
                if ((user.vaultFormat ?: 1) < EncryptionMigrationService.CURRENT_FORMAT) {
                    encryptionMigrationService.upgradeFormat(userId, key)
                    SecurityContext.setAuthenticatedUser(userRepository.findById(userId))
                }
                appState.initializeMasterPassword(password, key)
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
            val newIterations = MasterPasswordManager.Constants.DEFAULT_ITERATIONS
            val newKey = MasterPasswordManager.deriveKey(password, newSalt, newIterations)

            encryptionMigrationService.migrateLegacy(userId, legacyKey, newKey, newSalt, newIterations)
            legacyKey.fill(0)

            SecurityContext.setAuthenticatedUser(userRepository.findById(userId))
            appState.initializeMasterPassword(password, newKey)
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
     * Changes the master password: verifies the current one, then re-encrypts the whole vault under a key derived
     * from the new password and a new random salt. Everything happens in one transaction.
     */
    suspend fun changeMasterPassword(currentPassword: String, newPassword: String): Result<String> {
        val userId = SecurityContext.getUserId ?: return Result.Error("No authenticated user.")
        val user = userRepository.findById(userId) ?: return Result.Error("No authenticated user.")
        val salt = user.encryptionSalt
        val iterations = user.kdfIterations
        val keyCheck = user.keyCheck

        if (salt == null || iterations == null || keyCheck == null) {
            return Result.Error("Unlock the vault with your master password once before changing it.")
        }
        if (newPassword.length < MIN_MASTER_PASSWORD_LENGTH) {
            return Result.Error("The new master password must be at least $MIN_MASTER_PASSWORD_LENGTH characters.")
        }
        if (newPassword == currentPassword) {
            return Result.Error("The new master password is the same as the current one.")
        }

        val current = currentPassword.toCharArray()
        val next = newPassword.toCharArray()
        val oldKey = MasterPasswordManager.deriveKey(current, salt, iterations)
        try {
            if (!MasterPasswordManager.verifyKeyCheck(keyCheck, oldKey)) {
                return Result.Error("The current master password is wrong.")
            }

            val newSalt = MasterPasswordManager.generateSalt()
            val newIterations = MasterPasswordManager.Constants.DEFAULT_ITERATIONS
            val newKey = MasterPasswordManager.deriveKey(next, newSalt, newIterations)

            val skipped = encryptionMigrationService.reKey(userId, oldKey, newKey, newSalt, newIterations)
            SecurityContext.setAuthenticatedUser(userRepository.findById(userId))
            appState.initializeMasterPassword(next, newKey)
            newKey.fill(0)

            return Result.Success(
                if (skipped == 0) "Master password changed."
                else "Master password changed. $skipped unreadable value(s) were left as they were."
            )
        } catch (e: Exception) {
            logger.error(e.message, e)
            return Result.Error("Could not change the master password: ${e.message}")
        } finally {
            oldKey.fill(0)
            current.fill('\u0000')
            next.fill('\u0000')
        }
    }

    suspend fun register(username: String, email: String, password: String): Result<UserSummary> {
        delay(200)
        val auth = WindowsAuth.authenticate(username, password)
        if (auth is WindowsAuth.AuthResult.Failure) {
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
            runCatching { java.io.File(folder, name).takeIf { it.exists() }?.delete() }
        }
    }

}