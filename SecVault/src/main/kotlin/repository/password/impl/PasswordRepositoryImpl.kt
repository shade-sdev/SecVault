package repository.password.impl

import core.models.Result
import core.models.dto.PasswordDto
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.transactions.transaction
import org.slf4j.Logger
import repository.common.errors.DatabaseError
import repository.creditcard.CreditCardTable
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import repository.password.Password
import repository.password.PasswordHistory
import repository.password.PasswordHistoryTable
import repository.password.PasswordAttachment
import repository.password.PasswordAttachmentsTable
import repository.password.PasswordRepository
import repository.password.PasswordsTable
import java.time.LocalDateTime
import java.util.*

class PasswordRepositoryImpl(
    private val db: Database,
    private val logger: Logger
) : PasswordRepository {

    override suspend fun findById(id: UUID, includeDeleted: Boolean): Result<Password> = query {
        Password.findById(id)?.takeIf { includeDeleted || !it.deleted }?.let { Result.Success(it) } ?: Result.Error("Password not found")
    }

    override suspend fun findAllByUserId(userId: UUID, includeDeleted: Boolean): Result<List<Password>> = query {
        Result.Success(
            Password.find {
                if (includeDeleted) PasswordsTable.user eq userId
                else (PasswordsTable.user eq userId) and (PasswordsTable.deleted eq false)
            }.toList()
        )
    }

    override suspend fun save(password: PasswordDto): Result<Boolean> = query {
        Password.new {
            // Local time, like updates (the column default would be UTC).
            this.creationDateTime = LocalDateTime.now()
            this.lastUpdateDateTime = LocalDateTime.now()
            this.user = password.user
            this.username = password.userName
            this.email = password.email
            this.password = password.password
            this.name = password.name
            this.website = password.website
            this.websiteIcon = password.icon
            this.passwordCategory = password.passwordCategory
            this.totp = password.totp
            this.autoType = password.autoType
            this.notes = password.notes
            this.expires = password.expires
            this.customFields = password.customFields
            this.groupPath = password.groupPath
            this.tags = password.tags
            this.icon = password.entryIcon
            this.sshAgent = password.sshAgent
            this.createdBy = password.user.userName
            this.lastUpdatedBy = password.user.userName
        }
        Result.Success(true)
    }

    override suspend fun update(id: UUID, user: String, password: PasswordDto): Result<Boolean> = modify(id, user) {
        snapshot(it)
        it.username = password.userName
        it.email = password.email
        it.password = password.password
        it.name = password.name
        it.website = password.website
        it.websiteIcon = password.icon
        it.passwordCategory = password.passwordCategory
        it.totp = password.totp
        it.autoType = password.autoType
        it.notes = password.notes
        it.expires = password.expires
        it.customFields = password.customFields
        it.groupPath = password.groupPath
        it.tags = password.tags
        it.icon = password.entryIcon
        it.sshAgent = password.sshAgent
    }

    override suspend fun findHistory(id: UUID): Result<List<PasswordHistory>> = query {
        Result.Success(
            PasswordHistory.find { PasswordHistoryTable.password eq id }
                .orderBy(PasswordHistoryTable.changed to SortOrder.DESC)
                .toList()
        )
    }

    override suspend fun restoreVersion(id: UUID, historyId: UUID, user: String): Result<Boolean> {
        val version = query {
            PasswordHistory.findById(historyId)?.takeIf { it.password.id.value == id }?.let { Result.Success(it) }
                ?: Result.Error("That version no longer exists.")
        }
        if (version is Result.Error) return version
        val h = (version as Result.Success).data
        return modify(id, user) {
            snapshot(it)
            it.name = h.name
            it.username = h.username
            it.email = h.email
            it.password = h.secret
            it.website = h.website
            it.notes = h.notes
            it.totp = h.totp
            it.customFields = h.customFields
        }
    }

    override suspend fun clearHistory(id: UUID): Result<Boolean> = query {
        PasswordHistoryTable.deleteWhere { PasswordHistoryTable.password eq id }
        Result.Success(true)
    }

    /** Copies the entry's current (encrypted) values into its history and drops versions beyond the limit. */
    private fun snapshot(entry: Password) {
        PasswordHistory.new {
            password = entry
            name = entry.name
            username = entry.username
            email = entry.email
            secret = entry.password
            website = entry.website
            notes = entry.notes
            totp = entry.totp
            customFields = entry.customFields
            changed = entry.lastUpdateDateTime
        }
        PasswordHistory.find { PasswordHistoryTable.password eq entry.id }
            .orderBy(PasswordHistoryTable.changed to SortOrder.DESC)
            .drop(PasswordRepository.HISTORY_LIMIT)
            .forEach { it.delete() }
    }

    override suspend fun favorite(id: UUID, user: String): Result<Boolean> = modify(id, user) {
        it.favorite = !it.favorite
    }

    override suspend fun delete(id: UUID, user: String): Result<Boolean> = modify(id, user) {
        it.deleted = true
    }

    override suspend fun restore(id: UUID, user: String): Result<Boolean> = modify(id, user) {
        it.deleted = false
    }

    override suspend fun organize(id: UUID, groupPath: String?, tags: String?, user: String): Result<Boolean> = modify(id, user) {
        // "" clears the value; it's stored as null, like a save with an empty field.
        if (groupPath != null) it.groupPath = groupPath.ifEmpty { null }
        if (tags != null) it.tags = tags.ifEmpty { null }
    }

    override suspend fun purge(id: UUID): Result<Boolean> = query {
        Password.findById(id)?.let {
            PasswordHistoryTable.deleteWhere { PasswordHistoryTable.password eq id }
            PasswordAttachmentsTable.deleteWhere { PasswordAttachmentsTable.password eq id }
            it.delete()
            Result.Success(true)
        } ?: Result.Error("Password not found")
    }

    override suspend fun findFirstEncryptedField(userId: UUID): Result<String?> = query {
        val value = PasswordsTable
            .select(PasswordsTable.password)
            .where { (PasswordsTable.user eq userId) and (PasswordsTable.password neq "") }
            .limit(1)
            .firstOrNull()
            ?.get(PasswordsTable.password)
            ?: CreditCardTable
                .select(CreditCardTable.cvc, CreditCardTable.pin)
                .where {
                    (CreditCardTable.user eq userId) and
                            ((CreditCardTable.cvc.isNotNull() and (CreditCardTable.cvc neq "")) or
                                    (CreditCardTable.pin.isNotNull() and (CreditCardTable.pin neq "")))
                }
                .limit(1)
                .firstOrNull()
                ?.let { row -> row[CreditCardTable.cvc]?.takeIf { it.isNotBlank() } ?: row[CreditCardTable.pin] }
        Result.Success(value)
    }

    override suspend fun findAttachments(id: UUID): Result<List<PasswordAttachment>> = query {
        Result.Success(
            PasswordAttachment.find { PasswordAttachmentsTable.password eq id }
                .orderBy(PasswordAttachmentsTable.created to SortOrder.ASC)
                .toList()
        )
    }

    override suspend fun addAttachment(id: UUID, name: String, size: Long, data: ByteArray, user: String): Result<UUID> = query {
        val entry = Password.findById(id) ?: return@query Result.Error("Password not found")
        val attachment = PasswordAttachment.new {
            this.password = entry
            this.name = name
            this.size = size
            this.data = data
            this.created = LocalDateTime.now()
        }
        entry.lastUpdatedBy = user
        entry.lastUpdateDateTime = LocalDateTime.now()
        entry.version += 1
        Result.Success(attachment.id.value)
    }

    override suspend fun attachmentData(attachmentId: UUID): Result<ByteArray> = query {
        PasswordAttachment.findById(attachmentId)?.let { Result.Success(it.data) } ?: Result.Error("Attachment not found")
    }

    override suspend fun deleteAttachment(attachmentId: UUID, user: String): Result<Boolean> = query {
        val attachment = PasswordAttachment.findById(attachmentId) ?: return@query Result.Error("Attachment not found")
        val entry = attachment.password
        attachment.delete()
        entry.lastUpdatedBy = user
        entry.lastUpdateDateTime = LocalDateTime.now()
        entry.version += 1
        Result.Success(true)
    }

    private fun modify(id: UUID, user: String, change: (Password) -> Unit): Result<Boolean> = query {
        Password.findById(id)?.let {
            change(it)
            it.lastUpdatedBy = user
            it.lastUpdateDateTime = LocalDateTime.now()
            it.version += 1
            Result.Success(true)
        } ?: Result.Error("Password not found")
    }

    private fun <T> query(block: () -> Result<T>): Result<T> {
        return try {
            transaction(db) { block() }
        } catch (e: Exception) {
            logger.error(e.message, e)
            Result.Error(DatabaseError.fromException(e).extractMessage())
        }
    }

}
