package repository.password.impl

import core.models.Result
import core.models.dto.PasswordDto
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.transactions.transaction
import org.slf4j.Logger
import repository.common.errors.DatabaseError
import repository.creditcard.CreditCardTable
import repository.password.Password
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
            this.createdBy = password.user.userName
            this.lastUpdatedBy = password.user.userName
        }
        Result.Success(true)
    }

    override suspend fun update(id: UUID, user: String, password: PasswordDto): Result<Boolean> = modify(id, user) {
        it.username = password.userName
        it.email = password.email
        it.password = password.password
        it.name = password.name
        it.website = password.website
        it.websiteIcon = password.icon
        it.passwordCategory = password.passwordCategory
        it.totp = password.totp
        it.autoType = password.autoType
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

    override suspend fun purge(id: UUID): Result<Boolean> = query {
        Password.findById(id)?.let {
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
