package repository.user.impl

import core.models.Result
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.slf4j.Logger
import repository.common.errors.DatabaseError
import repository.user.UserProfile
import repository.user.UserProfileRepository
import repository.user.UserProfileTable
import java.time.LocalDateTime
import java.util.*

class UserProfileRepositoryImpl(
    private val db: Database,
    private val logger: Logger
) : UserProfileRepository {

    override suspend fun find(userId: UUID): Result<UserProfile> = query {
        val row = UserProfileTable.selectAll().where { UserProfileTable.user eq userId }.firstOrNull()
        Result.Success(
            row?.let {
                UserProfile(
                    displayName = it[UserProfileTable.displayName],
                    avatar = it[UserProfileTable.avatar],
                    background = it[UserProfileTable.background],
                    backgroundOpacity = it[UserProfileTable.backgroundOpacity],
                    backgroundBlur = it[UserProfileTable.backgroundBlur],
                )
            } ?: UserProfile()
        )
    }

    override suspend fun save(userId: UUID, profile: UserProfile): Result<UserProfile> = query {
        val exists = UserProfileTable.selectAll().where { UserProfileTable.user eq userId }.any()
        fun UserProfileTable.fill(it: org.jetbrains.exposed.v1.core.statements.UpdateBuilder<*>) {
            it[displayName] = profile.displayName?.trim()?.takeIf(String::isNotEmpty)
            it[avatar] = profile.avatar
            it[background] = profile.background
            it[backgroundOpacity] = profile.backgroundOpacity
            it[backgroundBlur] = profile.backgroundBlur
            it[updated] = LocalDateTime.now()
        }
        if (exists) {
            UserProfileTable.update({ UserProfileTable.user eq userId }) { UserProfileTable.fill(it) }
        } else {
            UserProfileTable.insert {
                it[user] = userId
                UserProfileTable.fill(it)
            }
        }
        Result.Success(profile)
    }

    private fun <T> query(block: () -> Result<T>): Result<T> = try {
        transaction(db) { block() }
    } catch (e: Exception) {
        logger.error(e.message, e)
        Result.Error(DatabaseError.fromException(e).extractMessage())
    }
}
