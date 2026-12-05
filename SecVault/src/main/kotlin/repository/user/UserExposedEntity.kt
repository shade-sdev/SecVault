package repository.user

import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.dao.java.UUIDEntity
import org.jetbrains.exposed.v1.dao.java.UUIDEntityClass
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
    val kdf: Column<String?> = text("kdf").nullable()
    val kdfMemoryKib: Column<Int?> = integer("kdf_memory_kib").nullable()
    val kdfParallelism: Column<Int?> = integer("kdf_parallelism").nullable()
    val keyFileRequired: Column<Boolean> = bool("key_file_required").default(false)
    val autoLockMinutes: Column<Int?> = integer("auto_lock_minutes").nullable()
    val lockOnSessionLock: Column<Boolean> = bool("lock_on_session_lock").default(true)
    val yubikeySlot: Column<Int?> = integer("yubikey_slot").nullable()
    val yubikeyChallenge: Column<String?> = text("yubikey_challenge").nullable()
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
    var kdf by UsersTable.kdf
    var kdfMemoryKib by UsersTable.kdfMemoryKib
    var kdfParallelism by UsersTable.kdfParallelism
    var keyFileRequired by UsersTable.keyFileRequired
    var autoLockMinutes by UsersTable.autoLockMinutes
    var lockOnSessionLock by UsersTable.lockOnSessionLock
    var yubikeySlot by UsersTable.yubikeySlot
    var yubikeyChallenge by UsersTable.yubikeyChallenge

    var creationDateTime by UsersTable.creationDateTime
    var createdBy by UsersTable.createdBy
    var lastUpdateDateTime by UsersTable.lastUpdateDateTime
    var lastUpdatedBy by UsersTable.lastUpdatedBy
    var version by UsersTable.version

}