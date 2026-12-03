package repository.note

import core.models.Result
import core.models.dto.NoteDto
import java.util.*

interface NoteRepository {

    suspend fun findById(id: UUID, includeDeleted: Boolean = false): Result<Note>

    suspend fun findAllByUserId(userId: UUID, includeDeleted: Boolean = false): Result<List<Note>>

    suspend fun save(note: NoteDto): Result<Boolean>

    suspend fun update(id: UUID, user: String, note: NoteDto): Result<Boolean>

    suspend fun favorite(id: UUID, user: String): Result<Boolean>

    /** Moves the entry to Recently deleted. */
    suspend fun delete(id: UUID, user: String): Result<Boolean>

    /** Brings a deleted entry back. */
    suspend fun restore(id: UUID, user: String): Result<Boolean>

    /** Removes the entry from the database for good. */
    suspend fun purge(id: UUID): Result<Boolean>

}
