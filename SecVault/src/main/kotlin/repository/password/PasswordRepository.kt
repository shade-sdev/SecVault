package repository.password

import core.models.Result
import core.models.dto.PasswordDto
import java.util.*

/**
 * Stores password entries. Every text value in a [PasswordDto] must already be encrypted.
 */
interface PasswordRepository {

    companion object {
        /** Versions kept per entry, like KeePassXC's default. */
        const val HISTORY_LIMIT = 10

        /** Largest file that can be attached to a login. */
        const val MAX_ATTACHMENT_BYTES = 25L * 1024 * 1024
    }

    suspend fun findById(id: UUID, includeDeleted: Boolean = false): Result<Password>

    suspend fun findAllByUserId(userId: UUID, includeDeleted: Boolean = false): Result<List<Password>>

    suspend fun save(password: PasswordDto): Result<Boolean>

    /** Updates the entry and keeps its previous values in its history (the last [HISTORY_LIMIT] versions). */
    suspend fun update(id: UUID, user: String, password: PasswordDto): Result<Boolean>

    /** Earlier versions of the entry, newest first. */
    suspend fun findHistory(id: UUID): Result<List<PasswordHistory>>

    /** Puts the values of an earlier version back (the current values go into the history). */
    suspend fun restoreVersion(id: UUID, historyId: UUID, user: String): Result<Boolean>

    /** Forgets the entry's earlier versions. */
    suspend fun clearHistory(id: UUID): Result<Boolean>

    suspend fun favorite(id: UUID, user: String): Result<Boolean>

    /** Moves the entry to Recently deleted. */
    suspend fun delete(id: UUID, user: String): Result<Boolean>

    /** Brings a deleted entry back. */
    suspend fun restore(id: UUID, user: String): Result<Boolean>

    /** Removes the entry from the database for good. */
    suspend fun purge(id: UUID): Result<Boolean>

    /**
     * Returns one encrypted value belonging to the user (a password, or a credit card CVC/PIN),
     * or null when the user has no encrypted data yet.
     */
    suspend fun findFirstEncryptedField(userId: UUID): Result<String?>

    /** Attachments of a login, oldest first. Names and data stay encrypted. */
    suspend fun findAttachments(id: UUID): Result<List<PasswordAttachment>> = Result.Error("Attachments are not supported.")

    /** Adds an attachment; [name] and [data] must already be encrypted. [size] is the plain size in bytes. */
    suspend fun addAttachment(id: UUID, name: String, size: Long, data: ByteArray, user: String): Result<UUID> =
        Result.Error("Attachments are not supported.")

    /** The encrypted contents of an attachment. */
    suspend fun attachmentData(attachmentId: UUID): Result<ByteArray> = Result.Error("Attachments are not supported.")

    suspend fun deleteAttachment(attachmentId: UUID, user: String): Result<Boolean> = Result.Error("Attachments are not supported.")

    /**
     * Changes only the group and/or tags (already encrypted; null leaves a value as it is, "" clears it), for bulk moves. Unlike
     * [update] this doesn't add a history version, since the login's credentials don't change.
     */
    suspend fun organize(id: UUID, groupPath: String?, tags: String?, user: String): Result<Boolean> =
        Result.Error("Bulk changes are not supported.")

}
