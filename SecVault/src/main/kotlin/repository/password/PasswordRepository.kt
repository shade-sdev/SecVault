package repository.password

import core.models.Result
import core.models.dto.PasswordDto
import java.util.*

/**
 * Stores password entries. Every text value in a [PasswordDto] must already be encrypted.
 */
interface PasswordRepository {

    suspend fun findById(id: UUID, includeDeleted: Boolean = false): Result<Password>

    suspend fun findAllByUserId(userId: UUID, includeDeleted: Boolean = false): Result<List<Password>>

    suspend fun save(password: PasswordDto): Result<Boolean>

    suspend fun update(id: UUID, user: String, password: PasswordDto): Result<Boolean>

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

}
