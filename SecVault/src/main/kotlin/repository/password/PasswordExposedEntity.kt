package repository.password

import org.jetbrains.exposed.dao.UUIDEntity
import org.jetbrains.exposed.dao.UUIDEntityClass
import org.jetbrains.exposed.dao.id.EntityID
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
    var deleted by PasswordsTable.deleted

    var creationDateTime by PasswordsTable.creationDateTime
    var createdBy by PasswordsTable.createdBy
    var lastUpdateDateTime by PasswordsTable.lastUpdateDateTime
    var lastUpdatedBy by PasswordsTable.lastUpdatedBy
    var version by PasswordsTable.version

}