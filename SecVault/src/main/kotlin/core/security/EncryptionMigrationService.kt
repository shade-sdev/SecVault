package core.security

import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.transactions.transaction
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import repository.creditcard.CreditCard
import repository.creditcard.CreditCardTable
import repository.note.Note
import repository.note.NotesTable
import repository.password.Password
import repository.password.PasswordHistory
import repository.password.PasswordHistoryTable
import repository.password.PasswordAttachment
import repository.password.PasswordAttachmentsTable
import repository.password.PasswordsTable
import repository.user.User
import java.time.LocalDateTime
import java.util.*

/**
 * Upgrades how a user's vault is encrypted. Each upgrade runs in one transaction, so a failure leaves the vault
 * exactly as it was.
 *
 * Vault formats (stored in `users.vault_format`):
 * - no salt: legacy key derivation (salt = master password); only passwords, CVCs and PINs encrypted
 * - 1: per-user random salt; passwords, card numbers, CVCs and PINs encrypted
 * - 2: every stored field encrypted (names, usernames, emails, websites, categories, card notes and expiry dates)
 */
/** The YubiKey slot and challenge a vault key was derived with; stored with the key settings. */
data class YubiKeyBinding(val slot: Int, val challenge: String)

class EncryptionMigrationService(
    private val db: Database,
    private val logger: Logger = LoggerFactory.getLogger(EncryptionMigrationService::class.java)
) {

    companion object {
        const val CURRENT_FORMAT = 2
    }

    /**
     * Moves a legacy vault to a key derived with a per-user random salt and the current format.
     *
     * Secrets that cannot be decrypted with the legacy key (for example, written with a different master password
     * by an older version) are left untouched; they show as unreadable entries in the app.
     *
     * @return The number of values that could not be decrypted.
     */
    fun migrateLegacy(userId: UUID, legacyKey: ByteArray, newKey: ByteArray, salt: String, params: MasterPasswordManager.KdfParams): Int {
        return transaction(db) {
            var skipped = 0

            fun reEncrypt(value: String?): String? {
                if (value.isNullOrBlank()) return value
                return try {
                    MasterPasswordManager.encryptString(MasterPasswordManager.decryptString(value, legacyKey), newKey)
                } catch (e: Exception) {
                    skipped++
                    value
                }
            }

            Password.find { PasswordsTable.user eq userId }.forEach { password ->
                password.password = reEncrypt(password.password) ?: password.password
            }

            CreditCard.find { CreditCardTable.user eq userId }.forEach { card ->
                card.cvc = reEncrypt(card.cvc)
                card.pin = reEncrypt(card.pin)
                card.number = encryptPlain(card.number, newKey) ?: card.number
            }

            encryptPlainFields(userId, newKey)
            storeKeySettings(userId, newKey, salt, params, keyFileRequired = false)

            if (skipped > 0) {
                logger.warn("Encryption migration for user {}: {} value(s) could not be decrypted and were left unchanged.", userId, skipped)
            }
            skipped
        }
    }

    /**
     * Upgrades a format-1 vault (salted key, only secrets encrypted) to the current format.
     */
    fun upgradeFormat(userId: UUID, key: ByteArray) {
        transaction(db) {
            encryptPlainFields(userId, key)
            val user = User.findById(userId) ?: throw IllegalStateException("User $userId not found")
            user.vaultFormat = CURRENT_FORMAT
            touch(user)
        }
    }

    /**
     * Re-encrypts every stored field of the user's vault (including deleted entries) from [oldKey] to [newKey] and
     * stores the new key settings. Used when the master password or key file changes, and to move a vault to a
     * stronger key derivation.
     *
     * @return The number of values that could not be decrypted with [oldKey] (left unchanged).
     */
    fun reKey(
        userId: UUID,
        oldKey: ByteArray,
        newKey: ByteArray,
        salt: String,
        params: MasterPasswordManager.KdfParams,
        keyFileRequired: Boolean,
        yubiKey: YubiKeyBinding? = null
    ): Int {
        return transaction(db) {
            var skipped = 0

            fun reEncrypt(value: String?): String? {
                if (value.isNullOrBlank()) return value
                return try {
                    MasterPasswordManager.encryptString(MasterPasswordManager.decryptString(value, oldKey), newKey)
                } catch (e: Exception) {
                    skipped++
                    value
                }
            }

            Password.find { PasswordsTable.user eq userId }.forEach { p ->
                p.name = reEncrypt(p.name) ?: p.name
                p.username = reEncrypt(p.username)
                p.email = reEncrypt(p.email)
                p.password = reEncrypt(p.password) ?: p.password
                p.website = reEncrypt(p.website)
                p.websiteIcon = reEncrypt(p.websiteIcon)
                p.passwordCategory = reEncrypt(p.passwordCategory)
                p.totp = reEncrypt(p.totp)
                p.autoType = reEncrypt(p.autoType)
                p.notes = reEncrypt(p.notes)
                p.expires = reEncrypt(p.expires)
                p.customFields = reEncrypt(p.customFields)
                p.groupPath = reEncrypt(p.groupPath)
                p.tags = reEncrypt(p.tags)
                p.icon = reEncrypt(p.icon)
                p.sshAgent = reEncrypt(p.sshAgent)

                PasswordAttachment.find { PasswordAttachmentsTable.password eq p.id }.forEach { a ->
                    a.name = reEncrypt(a.name) ?: a.name
                    try {
                        a.data = MasterPasswordManager.encryptBytes(MasterPasswordManager.decryptBytes(a.data, oldKey), newKey)
                    } catch (e: Exception) {
                        skipped++
                    }
                }

                PasswordHistory.find { PasswordHistoryTable.password eq p.id }.forEach { h ->
                    h.name = reEncrypt(h.name) ?: h.name
                    h.username = reEncrypt(h.username)
                    h.email = reEncrypt(h.email)
                    h.secret = reEncrypt(h.secret) ?: h.secret
                    h.website = reEncrypt(h.website)
                    h.notes = reEncrypt(h.notes)
                    h.totp = reEncrypt(h.totp)
                    h.customFields = reEncrypt(h.customFields)
                }
            }

            CreditCard.find { CreditCardTable.user eq userId }.forEach { c ->
                c.name = reEncrypt(c.name) ?: c.name
                c.number = reEncrypt(c.number) ?: c.number
                c.cvc = reEncrypt(c.cvc)
                c.pin = reEncrypt(c.pin)
                c.expiryDate = reEncrypt(c.expiryDate) ?: c.expiryDate
                c.notes = reEncrypt(c.notes)
            }

            Note.find { NotesTable.user eq userId }.forEach { n ->
                n.title = reEncrypt(n.title) ?: n.title
                n.content = reEncrypt(n.content) ?: n.content
            }

            storeKeySettings(userId, newKey, salt, params, keyFileRequired, yubiKey)

            if (skipped > 0) {
                logger.warn("Master password change for user {}: {} unreadable value(s) left unchanged.", userId, skipped)
            }
            skipped
        }
    }

    /**
     * Encrypts the fields that formats before 2 stored in plain text.
     */
    private fun encryptPlainFields(userId: UUID, key: ByteArray) {
        Password.find { PasswordsTable.user eq userId }.forEach { password ->
            password.name = encryptPlain(password.name, key) ?: password.name
            password.username = encryptPlain(password.username, key)
            password.email = encryptPlain(password.email, key)
            password.website = encryptPlain(password.website, key)
            password.websiteIcon = encryptPlain(password.websiteIcon, key)
            password.passwordCategory = encryptPlain(password.passwordCategory, key)
        }

        CreditCard.find { CreditCardTable.user eq userId }.forEach { card ->
            card.name = encryptPlain(card.name, key) ?: card.name
            card.expiryDate = encryptPlain(card.expiryDate, key) ?: card.expiryDate
            card.notes = encryptPlain(card.notes, key)
        }
    }

    private fun encryptPlain(value: String?, key: ByteArray): String? {
        if (value.isNullOrBlank()) return value
        return MasterPasswordManager.encryptString(value, key)
    }

    private fun storeKeySettings(
        userId: UUID,
        key: ByteArray,
        salt: String,
        params: MasterPasswordManager.KdfParams,
        keyFileRequired: Boolean,
        yubiKey: YubiKeyBinding? = null
    ) {
        val user = User.findById(userId) ?: throw IllegalStateException("User $userId not found")
        user.yubikeySlot = yubiKey?.slot
        user.yubikeyChallenge = yubiKey?.challenge
        user.encryptionSalt = salt
        user.kdf = params.algorithm.id
        user.kdfIterations = params.iterations
        user.kdfMemoryKib = params.memoryKib.takeIf { params.algorithm == MasterPasswordManager.KdfParams.Algorithm.ARGON2ID }
        user.kdfParallelism = params.parallelism.takeIf { params.algorithm == MasterPasswordManager.KdfParams.Algorithm.ARGON2ID }
        user.keyFileRequired = keyFileRequired
        user.keyCheck = MasterPasswordManager.createKeyCheck(key)
        user.vaultFormat = CURRENT_FORMAT
        touch(user)
    }

    private fun touch(user: User) {
        user.lastUpdatedBy = "system"
        user.lastUpdateDateTime = LocalDateTime.now()
        user.version += 1
    }

}
