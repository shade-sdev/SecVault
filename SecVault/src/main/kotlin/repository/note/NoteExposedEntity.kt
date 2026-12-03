package repository.note

import org.jetbrains.exposed.dao.UUIDEntity
import org.jetbrains.exposed.dao.UUIDEntityClass
import org.jetbrains.exposed.dao.id.EntityID
import repository.AuditableTable
import repository.user.User
import repository.user.UsersTable
import java.util.*

/**
 * Notes. Title and content are stored encrypted with the user's vault key.
 */
object NotesTable : AuditableTable(name = "notes") {
    val user = reference("user_id", UsersTable)
    val title = text("title")
    val content = text("content")
    val favorite = bool("favorite").default(false)
    val deleted = bool("deleted").default(false)
}

class Note(id: EntityID<UUID>) : UUIDEntity(id) {
    companion object : UUIDEntityClass<Note>(NotesTable)

    var user by User referencedOn NotesTable.user
    var title by NotesTable.title
    var content by NotesTable.content
    var favorite by NotesTable.favorite
    var deleted by NotesTable.deleted

    var creationDateTime by NotesTable.creationDateTime
    var createdBy by NotesTable.createdBy
    var lastUpdateDateTime by NotesTable.lastUpdateDateTime
    var lastUpdatedBy by NotesTable.lastUpdatedBy
    var version by NotesTable.version
}
