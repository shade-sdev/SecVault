package repository.note.impl

import core.models.Result
import core.models.dto.NoteDto
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.Logger
import repository.common.errors.DatabaseError
import repository.note.Note
import repository.note.NoteRepository
import repository.note.NotesTable
import java.time.LocalDateTime
import java.util.*

class NoteRepositoryImpl(
    private val db: Database,
    private val logger: Logger
) : NoteRepository {

    override suspend fun findById(id: UUID, includeDeleted: Boolean): Result<Note> = query {
        Note.findById(id)?.takeIf { includeDeleted || !it.deleted }?.let { Result.Success(it) } ?: Result.Error("Note not found")
    }

    override suspend fun findAllByUserId(userId: UUID, includeDeleted: Boolean): Result<List<Note>> = query {
        Result.Success(
            Note.find {
                if (includeDeleted) NotesTable.user eq userId
                else (NotesTable.user eq userId) and (NotesTable.deleted eq false)
            }.toList()
        )
    }

    override suspend fun save(note: NoteDto): Result<Boolean> = query {
        Note.new {
            // Local time, like updates (the column default would be UTC).
            this.creationDateTime = LocalDateTime.now()
            this.lastUpdateDateTime = LocalDateTime.now()
            user = note.user
            title = note.title
            content = note.content
            favorite = note.favorite
            deleted = note.deleted
            createdBy = note.user.userName
            lastUpdatedBy = note.user.userName
        }
        Result.Success(true)
    }

    override suspend fun update(id: UUID, user: String, note: NoteDto): Result<Boolean> = modify(id, user) {
        it.title = note.title
        it.content = note.content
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
        Note.findById(id)?.let {
            it.delete()
            Result.Success(true)
        } ?: Result.Error("Note not found")
    }

    private fun modify(id: UUID, user: String, change: (Note) -> Unit): Result<Boolean> = query {
        Note.findById(id)?.let {
            change(it)
            it.lastUpdatedBy = user
            it.lastUpdateDateTime = LocalDateTime.now()
            it.version += 1
            Result.Success(true)
        } ?: Result.Error("Note not found")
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
