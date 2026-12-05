package repository.password

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.dao.java.UUIDEntity
import org.jetbrains.exposed.v1.dao.java.UUIDEntityClass
import org.jetbrains.exposed.v1.javatime.datetime
import repository.AuditableTable
import repository.user.User
import repository.user.UsersTable
import java.util.*

object PasswordsTable : AuditableTable(name = "passwords") {
    val user = reference("user_id", UsersTable)
    val name = text("name")
    val username = text("username").nullable()
    val email = text("email").nullable()
    val password = text("password")
    val website = text("website").nullable()
    val websiteIcon = text("website_icon").nullable()
    val favorite = bool("favorite").default(false)
    val passwordCategory = text("password_category").nullable()
    val totp = text("totp").nullable()
    val autoType = text("auto_type").nullable()
    val notes = text("notes").nullable()
    val expires = text("expires").nullable()
    val customFields = text("custom_fields").nullable()
    val groupPath = text("group_path").nullable()
    val tags = text("tags").nullable()
    val icon = text("icon").nullable()
    val sshAgent = text("ssh_agent").nullable()
    val deleted = bool("deleted").default(false)
}

class Password(id: EntityID<UUID>) : UUIDEntity(id) {
    companion object : UUIDEntityClass<Password>(PasswordsTable)

    var user by User referencedOn PasswordsTable.user
    var name by PasswordsTable.name
    var username by PasswordsTable.username
    var email by PasswordsTable.email
    var password by PasswordsTable.password
    var website by PasswordsTable.website
    var websiteIcon by PasswordsTable.websiteIcon
    var favorite by PasswordsTable.favorite
    var passwordCategory by PasswordsTable.passwordCategory
    var totp by PasswordsTable.totp
    var autoType by PasswordsTable.autoType
    var notes by PasswordsTable.notes
    var expires by PasswordsTable.expires
    var customFields by PasswordsTable.customFields
    var groupPath by PasswordsTable.groupPath
    var tags by PasswordsTable.tags
    var icon by PasswordsTable.icon
    var sshAgent by PasswordsTable.sshAgent
    var deleted by PasswordsTable.deleted

    var creationDateTime by PasswordsTable.creationDateTime
    var createdBy by PasswordsTable.createdBy
    var lastUpdateDateTime by PasswordsTable.lastUpdateDateTime
    var lastUpdatedBy by PasswordsTable.lastUpdatedBy
    var version by PasswordsTable.version

}

/** Earlier versions of a login. Values stay encrypted, exactly as they were stored in [PasswordsTable]. */
object PasswordHistoryTable : org.jetbrains.exposed.v1.core.dao.id.java.UUIDTable(name = "password_history") {
    val password = reference("password_id", PasswordsTable, onDelete = org.jetbrains.exposed.v1.core.ReferenceOption.CASCADE)
    val name = text("name")
    val username = text("username").nullable()
    val email = text("email").nullable()
    val secret = text("password")
    val website = text("website").nullable()
    val notes = text("notes").nullable()
    val totp = text("totp").nullable()
    val customFields = text("custom_fields").nullable()
    val changed = datetime("changed_date_time")
}

class PasswordHistory(id: EntityID<UUID>) : UUIDEntity(id) {
    companion object : UUIDEntityClass<PasswordHistory>(PasswordHistoryTable)

    var password by Password referencedOn PasswordHistoryTable.password
    var name by PasswordHistoryTable.name
    var username by PasswordHistoryTable.username
    var email by PasswordHistoryTable.email
    var secret by PasswordHistoryTable.secret
    var website by PasswordHistoryTable.website
    var notes by PasswordHistoryTable.notes
    var totp by PasswordHistoryTable.totp
    var customFields by PasswordHistoryTable.customFields
    var changed by PasswordHistoryTable.changed
}

/** Files attached to a login. [name] is encrypted text, [data] encrypted bytes (see [core.security.MasterPasswordManager.encryptBytes]). */
object PasswordAttachmentsTable : org.jetbrains.exposed.v1.core.dao.id.java.UUIDTable(name = "password_attachments") {
    val password = reference("password_id", PasswordsTable, onDelete = org.jetbrains.exposed.v1.core.ReferenceOption.CASCADE)
    val name = text("name")
    val size = long("size")
    val data = binary("data")
    val created = datetime("created_date_time")
}

class PasswordAttachment(id: EntityID<UUID>) : UUIDEntity(id) {
    companion object : UUIDEntityClass<PasswordAttachment>(PasswordAttachmentsTable)

    var password by Password referencedOn PasswordAttachmentsTable.password
    var name by PasswordAttachmentsTable.name
    var size by PasswordAttachmentsTable.size
    var data by PasswordAttachmentsTable.data
    var created by PasswordAttachmentsTable.created
}
