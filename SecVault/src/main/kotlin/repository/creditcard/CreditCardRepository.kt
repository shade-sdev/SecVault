package repository.creditcard

import core.models.Result
import core.models.dto.CreditCardDto
import java.util.*

/**
 * Stores credit cards. Every text value in a [CreditCardDto] must already be encrypted.
 */
interface CreditCardRepository {

    suspend fun findById(id: UUID, includeDeleted: Boolean = false): Result<CreditCard>

    suspend fun findAllByUserId(userId: UUID, includeDeleted: Boolean = false): Result<List<CreditCard>>

    suspend fun save(creditCardDto: CreditCardDto): Result<Boolean>

    suspend fun update(id: UUID, user: String, creditCardDto: CreditCardDto): Result<Boolean>

    suspend fun favorite(id: UUID, user: String): Result<Boolean>

    /** Moves the entry to Recently deleted. */
    suspend fun delete(id: UUID, user: String): Result<Boolean>

    /** Brings a deleted entry back. */
    suspend fun restore(id: UUID, user: String): Result<Boolean>

    /** Removes the entry from the database for good. */
    suspend fun purge(id: UUID): Result<Boolean>

}
