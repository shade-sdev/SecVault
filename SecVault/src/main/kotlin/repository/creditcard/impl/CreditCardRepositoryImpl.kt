package repository.creditcard.impl

import core.models.Result
import core.models.dto.CreditCardDto
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.dao.load
import org.jetbrains.exposed.v1.dao.with
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.Logger
import repository.common.errors.DatabaseError
import repository.creditcard.CreditCard
import repository.creditcard.CreditCardRepository
import repository.creditcard.CreditCardTable
import java.time.LocalDateTime
import java.util.*

class CreditCardRepositoryImpl(
    private val db: Database,
    private val logger: Logger
) : CreditCardRepository {

    override suspend fun findById(id: UUID, includeDeleted: Boolean): Result<CreditCard> = query {
        CreditCard.findById(id)?.takeIf { includeDeleted || !it.deleted }?.load(CreditCard::owner)
            ?.let { Result.Success(it) } ?: Result.Error("Credit Card not found")
    }

    override suspend fun findAllByUserId(userId: UUID, includeDeleted: Boolean): Result<List<CreditCard>> = query {
        Result.Success(
            CreditCard.find {
                if (includeDeleted) CreditCardTable.user eq userId
                else (CreditCardTable.user eq userId) and (CreditCardTable.deleted eq false)
            }.with(CreditCard::owner).toList()
        )
    }

    override suspend fun save(creditCardDto: CreditCardDto): Result<Boolean> = query {
        CreditCard.new {
            // Local time, like updates (the column default would be UTC).
            this.creationDateTime = LocalDateTime.now()
            this.lastUpdateDateTime = LocalDateTime.now()
            this.user = creditCardDto.user
            this.expiryDate = creditCardDto.expiryDate
            this.number = creditCardDto.number
            this.cvc = creditCardDto.cvc
            this.pin = creditCardDto.pin
            this.notes = creditCardDto.notes
            this.owner = creditCardDto.owner
            this.name = creditCardDto.name
            this.createdBy = creditCardDto.user.userName
            this.lastUpdatedBy = creditCardDto.user.userName
        }
        Result.Success(true)
    }

    override suspend fun update(id: UUID, user: String, creditCardDto: CreditCardDto): Result<Boolean> = modify(id, user) {
        it.owner = creditCardDto.owner
        it.name = creditCardDto.name
        it.number = creditCardDto.number
        it.cvc = creditCardDto.cvc
        it.pin = creditCardDto.pin
        it.notes = creditCardDto.notes
        it.expiryDate = creditCardDto.expiryDate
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
        CreditCard.findById(id)?.let {
            it.delete()
            Result.Success(true)
        } ?: Result.Error("Credit Card not found")
    }

    private fun modify(id: UUID, user: String, change: (CreditCard) -> Unit): Result<Boolean> = query {
        CreditCard.findById(id)?.let {
            change(it)
            it.lastUpdatedBy = user
            it.lastUpdateDateTime = LocalDateTime.now()
            it.version += 1
            Result.Success(true)
        } ?: Result.Error("Credit Card not found")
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
