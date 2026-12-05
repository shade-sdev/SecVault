package repository.google

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.IdTable
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.dao.Entity
import org.jetbrains.exposed.v1.dao.EntityClass
import org.jetbrains.exposed.v1.javatime.datetime
import repository.user.User
import repository.user.UsersTable
import java.util.*

object GoogleDriveConfigTable : IdTable<UUID>(name = "google_drive_config") {
    override val id = javaUUID("user_id").entityId().references(UsersTable.id)
    val configFile = blob("config_file").nullable()
    val credential = blob("stored_credential").nullable()
    val folderId = text("folder_id").nullable()
    val lastBackupId = text("last_backup_id").nullable()
    val lastBackupDate = datetime("last_backup_date").nullable()
    val shareEmail = text("share_email").nullable()
    val lastBackupHash = text("last_backup_hash").nullable()
}

class GoogleDriveConfig(id: EntityID<UUID>) : Entity<UUID>(id) {
    companion object : EntityClass<UUID, GoogleDriveConfig>(GoogleDriveConfigTable)

    var user by User referencedOn GoogleDriveConfigTable.id
    var configFile by GoogleDriveConfigTable.configFile
    var credential by GoogleDriveConfigTable.credential
    var folderId by GoogleDriveConfigTable.folderId
    var lastBackupId by GoogleDriveConfigTable.lastBackupId
    var lastBackupDate by GoogleDriveConfigTable.lastBackupDate
    var shareEmail by GoogleDriveConfigTable.shareEmail
    var lastBackupHash by GoogleDriveConfigTable.lastBackupHash
}