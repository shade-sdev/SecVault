package repository.user

import org.jetbrains.exposed.dao.UUIDEntity
import org.jetbrains.exposed.dao.UUIDEntityClass
import org.jetbrains.exposed.dao.id.EntityID
import org.jetbrains.exposed.sql.Column
import repository.AuditableTable
import java.util.*

object UsersTable : AuditableTable(name = "users") {
    val userName: Column<String> = varchar("user_name", 255).uniqueIndex()
    val email: Column<String> = varchar("email", 255).uniqueIndex()
    val secretKey: Column<String> = text("secret_key")
    val encryptionSalt: Column<String?> = text("encryption_salt").nullable()
    val kdfIterations: Column<Int?> = integer("kdf_iterations").nullable()
    val keyCheck: Column<String?> = text("key_check").nullable()
    val vaultFormat: Column<Int?> = integer("vault_format").nullable()
}

class User(id: EntityID<UUID>) : UUIDEntity(id) {
    companion object : UUIDEntityClass<User>(UsersTable)

    var userName by UsersTable.userName
    var email by UsersTable.email
    var secretKey by UsersTable.secretKey
    var encryptionSalt by UsersTable.encryptionSalt
    var kdfIterations by UsersTable.kdfIterations
    var keyCheck by UsersTable.keyCheck
    var vaultFormat by UsersTable.vaultFormat

    var creationDateTime by UsersTable.creationDateTime
    var createdBy by UsersTable.createdBy
    var lastUpdateDateTime by UsersTable.lastUpdateDateTime
    var lastUpdatedBy by UsersTable.lastUpdatedBy
    var version by UsersTable.version

}