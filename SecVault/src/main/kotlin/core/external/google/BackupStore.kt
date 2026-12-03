package core.external.google

import com.google.api.services.drive.Drive

/**
 * Where backups are stored. [BackupJob][core.job.BackupJob] only talks to this interface, so the sync logic can be
 * tested without Google Drive.
 */
interface BackupStore {

    fun isFolderAccessible(folderId: String): Boolean

    /** Creates a folder shared (as writer) with [shareWith] and returns its id. */
    fun createFolder(name: String, shareWith: String): String

    /** Removes access for anyone but [email] and the owner; returns who lost access. */
    fun restrictFolderAccess(folderId: String, email: String): List<String>

    fun isFileInFolder(fileId: String, folderId: String): Boolean

    /** Creates a file and returns its id. */
    fun createFile(folderId: String, name: String, data: ByteArray): String

    /** Replaces a file's contents and name, keeping its id (Drive keeps earlier versions in the file's history). */
    fun updateFile(fileId: String, name: String, data: ByteArray)

}

class GoogleDriveBackupStore(private val drive: Drive) : BackupStore {

    override fun isFolderAccessible(folderId: String) = GoogleDriveService.isFolderAccessible(drive, folderId)

    override fun createFolder(name: String, shareWith: String) = GoogleDriveService.createFolder(drive, name, shareWith)

    override fun restrictFolderAccess(folderId: String, email: String) =
        GoogleDriveService.restrictFolderAccess(drive, folderId, email)

    override fun isFileInFolder(fileId: String, folderId: String) = GoogleDriveService.isFileInFolder(drive, fileId, folderId)

    override fun createFile(folderId: String, name: String, data: ByteArray) =
        GoogleDriveService.createFile(drive, folderId, name, data)

    override fun updateFile(fileId: String, name: String, data: ByteArray) =
        GoogleDriveService.updateFile(drive, fileId, name, data)

}
