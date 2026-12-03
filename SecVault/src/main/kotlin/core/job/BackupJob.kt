package core.job

import com.google.api.services.drive.DriveScopes
import com.google.auth.oauth2.GoogleCredentials
import core.AppState
import core.external.google.BackupStore
import core.external.google.GoogleDriveBackupStore
import core.external.google.GoogleDriveService
import core.models.Result
import core.models.dto.GoogleDriveConfigDto
import core.security.SecurityContext
import core.service.ExcelExportService
import core.service.TrayService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import repository.google.GoogleDriveConfig
import repository.google.GoogleDriveConfigRepository
import repository.user.UserRepository
import java.awt.TrayIcon
import java.io.ByteArrayInputStream
import java.time.LocalDateTime

/**
 * Keeps one backup file in Google Drive in sync with the vault.
 *
 * The backup folder holds a single file, [BACKUP_FILE_NAME]. Each run exports the vault and, if anything changed
 * since the last sync, replaces that file's contents. Drive keeps the earlier contents in the file's version
 * history. The file is only created when it doesn't exist yet (first backup, new folder, or deleted file).
 */
class BackupJob(
    private val userRepository: UserRepository,
    private val googleDriveConfigRepository: GoogleDriveConfigRepository,
    private val exportService: ExcelExportService,
    private val appState: AppState,
    private val storeFactory: (GoogleCredentials) -> BackupStore = { GoogleDriveBackupStore(GoogleDriveService.create(it)) },
    private val notify: (String, TrayIcon.MessageType) -> Unit = { message, type ->
        TrayService.showNotification("SecVault", message, type)
    },
    private val logger: Logger = LoggerFactory.getLogger(BackupJob::class.java)
) {

    companion object {
        const val BACKUP_FILE_NAME = "SecVault_Backup.xlsx"
        const val FOLDER_NAME = "SecVault"
    }

    /** Backups can start from several places at once (unlock, Settings); run them one at a time. */
    private val mutex = Mutex()

    /**
     * Syncs the vault to the backup file.
     *
     * @return A message describing what happened ("synced" or "already up to date"), or an error.
     */
    suspend fun start(): Result<String> = mutex.withLock { sync() }

    private suspend fun sync(): Result<String> {
        val credential = SecurityContext.getGoogleCredential
        val user = SecurityContext.authenticatedUser

        if (credential == null || !appState.isMasterPasswordPresent()) {
            logger.warn("Google credential or master password is not set up, skipping backup job.")
            return Result.Error("No google credential.")
        }

        if (user == null) {
            logger.warn("No authenticated user, skipping backup job.")
            return Result.Error("No authenticated user.")
        }

        if (!userRepository.hasUserData(user.id.value)) {
            logger.warn("No data skipping backup job.")
            return Result.Error("No data skipping backup job.")
        }

        val config = when (val configResult = googleDriveConfigRepository.findByUserId(user.id.value)) {
            is Result.Error -> {
                logger.warn("Config not found skipping backup job")
                return Result.Error("Skipping backup job.")
            }

            is Result.Success<GoogleDriveConfig> -> configResult.data
        }

        val configFile = config.configFile?.bytes
        if (configFile == null || configFile.isEmpty()) {
            logger.warn("Google Drive config file is missing, skipping backup job.")
            return Result.Error("Google Drive config file is missing.")
        }

        val email = config.shareEmail?.takeIf { it.isNotBlank() }
            ?: return Result.Error("Confirm the email to share backups with in Settings before backing up.")

        return try {
            val store = storeFactory(credential)

            var folderId = config.folderId?.takeIf { store.isFolderAccessible(it) }
            if (folderId != null) {
                val removed = store.restrictFolderAccess(folderId, email)
                if (removed.isNotEmpty()) {
                    logger.warn("Removed backup folder access for: {}", removed.joinToString())
                }
            } else {
                if (config.folderId != null) {
                    logger.warn("Backup folder {} is no longer accessible, creating a new one.", config.folderId)
                }
                folderId = store.createFolder(FOLDER_NAME, email)
                // Persist the folder right away so a failed upload doesn't create another folder next time.
                googleDriveConfigRepository.save(GoogleDriveConfigDto(user = user, configFile = configFile, folderId = folderId))
            }

            val export = when (val exportResult = exportService.exportExcel()) {
                is Result.Error -> {
                    logger.error("Failed to export ${exportResult.message}")
                    return Result.Error(exportResult.message)
                }

                is Result.Success -> exportResult.data
            }

            val existingFileId = config.lastBackupId?.takeIf { store.isFileInFolder(it, folderId) }
            if (existingFileId != null && config.lastBackupHash == export.fingerprint) {
                logger.info("Backup file is already up to date.")
                return Result.Success("Backup is already up to date.")
            }

            notify("Backup in progress...", TrayIcon.MessageType.INFO)

            val fileId = if (existingFileId != null) {
                store.updateFile(existingFileId, BACKUP_FILE_NAME, export.data)
                existingFileId
            } else {
                store.createFile(folderId, BACKUP_FILE_NAME, export.data)
            }

            val saveResult = googleDriveConfigRepository.save(
                GoogleDriveConfigDto(
                    user = user,
                    configFile = configFile,
                    folderId = folderId,
                    lastBackupId = fileId,
                    lastBackupDate = LocalDateTime.now(),
                    lastBackupHash = export.fingerprint,
                )
            )
            if (saveResult is Result.Error) {
                logger.error("Backup uploaded but config update failed: ${saveResult.message}")
            }

            notify("Backup synced", TrayIcon.MessageType.INFO)
            Result.Success(if (existingFileId != null) "Backup synced." else "Backup file created.")
        } catch (e: Exception) {
            logger.error("Backup failed: ${e.message}", e)
            notify("Backup failed", TrayIcon.MessageType.ERROR)
            Result.Error("Backup failed: ${e.message ?: "unknown error"}")
        }
    }

    /**
     * Permanently deletes "SecVault" backup folders and backup files owned by the service account, except the
     * current backup folder and the current backup file. This removes folders older versions left behind (one of
     * them shared with a hard-coded address) and the timestamped copies older versions uploaded on every backup.
     * Folders from before the scope was narrowed aren't visible with `drive.file`, so this one operation uses a
     * full-Drive credential that is created for the call and discarded afterwards.
     *
     * @return A summary of what was deleted.
     */
    suspend fun deleteOldBackups(): Result<String> = withContext(Dispatchers.IO) {
        val userId = SecurityContext.getUserId ?: return@withContext Result.Error("No authenticated user.")
        val config = when (val result = googleDriveConfigRepository.findByUserId(userId)) {
            is Result.Error -> return@withContext Result.Error("Upload your Google service account file first.")
            is Result.Success -> result.data
        }
        val configFile = config.configFile?.bytes?.takeIf { it.isNotEmpty() }
            ?: return@withContext Result.Error("Upload your Google service account file first.")

        try {
            val credential = GoogleCredentials.fromStream(ByteArrayInputStream(configFile))
                .createScoped(listOf(DriveScopes.DRIVE))
            val drive = GoogleDriveService.create(credential)
            val deleted = GoogleDriveService.deleteOldBackups(drive, keepFolderId = config.folderId, keepFileId = config.lastBackupId)
            logger.info("Deleted {} old backup item(s).", deleted)
            Result.Success(if (deleted == 0) "No old backups found." else "Deleted $deleted old backup item(s).")
        } catch (e: Exception) {
            logger.error("Deleting old backups failed: ${e.message}", e)
            Result.Error("Deleting old backups failed: ${e.message ?: "unknown error"}")
        }
    }

}
