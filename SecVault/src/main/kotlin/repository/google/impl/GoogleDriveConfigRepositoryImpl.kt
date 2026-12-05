package repository.google.impl

import core.models.Result
import core.models.dto.GoogleDriveConfigDto
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.statements.api.ExposedBlob
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.Logger
import repository.common.errors.DatabaseError
import repository.google.GoogleDriveConfig
import repository.google.GoogleDriveConfigRepository
import repository.google.GoogleDriveConfigTable
import java.util.*

class GoogleDriveConfigRepositoryImpl(
    private val db: Database,
    private val logger: Logger
) : GoogleDriveConfigRepository {

    override suspend fun save(config: GoogleDriveConfigDto): Result<Boolean> {
        return try {
            transaction(db) {
                val existingConfig =
                    GoogleDriveConfig.find { GoogleDriveConfigTable.id eq config.user.id }.singleOrNull()

                if (existingConfig != null) {
                    // Only overwrite what the caller provided; uploading a new config file must not
                    // wipe the backup folder, history or confirmed share email.
                    existingConfig.configFile = ExposedBlob(config.configFile)
                    config.storedCredential?.let { existingConfig.credential = ExposedBlob(it) }
                    config.folderId?.let { existingConfig.folderId = it }
                    config.lastBackupId?.let { existingConfig.lastBackupId = it }
                    config.lastBackupDate?.let { existingConfig.lastBackupDate = it }
                    config.shareEmail?.let { existingConfig.shareEmail = it }
                    config.lastBackupHash?.let { existingConfig.lastBackupHash = it }
                } else {
                    GoogleDriveConfig.new {
                        user = config.user
                        configFile = ExposedBlob(config.configFile)
                        credential = config.storedCredential?.let { ExposedBlob(it) }
                        folderId = config.folderId
                        lastBackupId = config.lastBackupId
                        lastBackupDate = config.lastBackupDate
                        shareEmail = config.shareEmail
                        lastBackupHash = config.lastBackupHash
                    }
                }
            }
            Result.Success(true)
        } catch (e: Exception) {
            logger.error(e.message, e)
            Result.Error(DatabaseError.fromException(e).extractMessage())
        }
    }

    override suspend fun updateShareEmail(userId: UUID, email: String): Result<Boolean> {
        return try {
            transaction(db) {
                GoogleDriveConfig.find { GoogleDriveConfigTable.id eq userId }.firstOrNull()
                    ?.let {
                        it.shareEmail = email
                        Result.Success(true)
                    }
                    ?: Result.Error("Upload your Google service account file first.")
            }
        } catch (e: Exception) {
            logger.error(e.message, e)
            Result.Error(DatabaseError.fromException(e).extractMessage())
        }
    }

    override suspend fun resetFolder(userId: UUID): Result<Boolean> {
        return try {
            transaction(db) {
                val config = GoogleDriveConfig.find { GoogleDriveConfigTable.id eq userId }.firstOrNull()

                config?.apply {
                    folderId = null
                    lastBackupId = null
                    lastBackupDate = null
                    lastBackupHash = null
                }

                config?.let { Result.Success(true) } ?: Result.Error("Config not found")
            }
        } catch (e: Exception) {
            logger.error(e.message, e)
            Result.Error(DatabaseError.fromException(e).extractMessage())
        }
    }

    override suspend fun findByUserId(userId: UUID): Result<GoogleDriveConfig> {
        return try {
            return transaction(db) {
                GoogleDriveConfig.find { GoogleDriveConfigTable.id eq userId }.singleOrNull()
            }?.let { Result.Success(it) } ?: Result.Error("Config file not found")
        } catch (e: Exception) {
            logger.error(e.message, e)
            Result.Error(DatabaseError.fromException(e).extractMessage())
        }
    }

}