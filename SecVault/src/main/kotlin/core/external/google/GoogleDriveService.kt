package core.external.google

import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport
import com.google.api.client.http.ByteArrayContent
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.model.Permission
import com.google.auth.http.HttpCredentialsAdapter
import com.google.auth.oauth2.GoogleCredentials

/**
 * Service object for interacting with Google Drive.
 */
object GoogleDriveService {

    fun create(credential: GoogleCredentials): Drive {
        return Drive.Builder(
            GoogleNetHttpTransport.newTrustedTransport(),
            GsonFactory.getDefaultInstance(),
            HttpCredentialsAdapter(credential)
        )
            .setApplicationName("Drive Upload Desktop")
            .build()
    }

    fun createFolder(drive: Drive, folderName: String, email: String): String {
        val folderMetadata = com.google.api.services.drive.model.File().apply {
            name = folderName
            mimeType = "application/vnd.google-apps.folder"
        }

        val folder = drive.files().create(folderMetadata)
            .setFields("id")
            .execute()

        val permission = Permission().apply {
            type = "user"
            role = "writer"
            emailAddress = email
        }

        drive.permissions().create(folder.id, permission)
            .execute()

        return folder.id
    }

    /**
     * Returns true if the folder exists, is not trashed, and this app can still reach it with the drive.file scope.
     * Folders created before the scope was narrowed, or deleted by the user, return false.
     */
    fun isFolderAccessible(drive: Drive, folderId: String): Boolean {
        return try {
            val folder = drive.files().get(folderId).setFields("id,trashed").execute()
            folder.trashed != true
        } catch (e: GoogleJsonResponseException) {
            if (e.statusCode == 403 || e.statusCode == 404) false else throw e
        }
    }

    /**
     * Makes sure the backup folder is shared only with [email].
     * Removes access for any other user, group, domain or link (for example the address older versions
     * shared every folder with), and adds [email] as a writer if it is missing. The owner is never touched.
     *
     * @return The email addresses (or permission types) whose access was removed.
     */
    fun restrictFolderAccess(drive: Drive, folderId: String, email: String): List<String> {
        val permissions = drive.permissions().list(folderId)
            .setFields("permissions(id,type,role,emailAddress)")
            .execute()
            .permissions
            .orEmpty()

        val removed = mutableListOf<String>()
        var userHasAccess = false

        permissions.forEach { permission ->
            when {
                permission.role == "owner" -> Unit
                permission.type == "user" && permission.emailAddress.equals(email, ignoreCase = true) -> userHasAccess = true
                else -> {
                    drive.permissions().delete(folderId, permission.id).execute()
                    removed += permission.emailAddress ?: permission.type
                }
            }
        }

        if (!userHasAccess) {
            drive.permissions().create(
                folderId,
                Permission().apply {
                    type = "user"
                    role = "writer"
                    emailAddress = email
                }
            ).execute()
        }

        return removed
    }

    /**
     * Permanently deletes every "SecVault" folder and every backup file owned by this account, except the current
     * folder [keepFolderId] and the current backup file [keepFileId]. Needs a full-Drive credential: folders from before the scope was narrowed are not visible
     * with drive.file.
     *
     * @return The number of folders and files deleted.
     */
    fun deleteOldBackups(drive: Drive, keepFolderId: String?, keepFileId: String?): Int {
        val folders = listAll(drive, "mimeType = 'application/vnd.google-apps.folder' and name = 'SecVault' and 'me' in owners")
            .filter { it.id != keepFolderId }
        folders.forEach { drive.files().delete(it.id).execute() } // deletes the folder's contents too

        // Old timestamped exports anywhere (including the current folder) and stray copies of the backup file.
        val strayFiles = listAll(drive, "(name contains 'SecVault_Export_' or name contains 'SecVault_Backup') and 'me' in owners")
            .filter { it.id != keepFileId }
        strayFiles.forEach { file ->
            runCatching { drive.files().delete(file.id).execute() } // may already be gone with its folder
        }

        return folders.size + strayFiles.size
    }

    private fun listAll(drive: Drive, query: String): List<com.google.api.services.drive.model.File> {
        val files = mutableListOf<com.google.api.services.drive.model.File>()
        var pageToken: String? = null
        do {
            val page = drive.files().list()
                .setQ("$query and trashed = false")
                .setFields("nextPageToken, files(id, name, parents)")
                .setPageToken(pageToken)
                .execute()
            files += page.files.orEmpty()
            pageToken = page.nextPageToken
        } while (pageToken != null)
        return files
    }

    /**
     * Returns true if the file exists, is not trashed, and sits in [folderId].
     */
    fun isFileInFolder(drive: Drive, fileId: String, folderId: String): Boolean {
        return try {
            val file = drive.files().get(fileId).setFields("id,trashed,parents").execute()
            file.trashed != true && file.parents.orEmpty().contains(folderId)
        } catch (e: GoogleJsonResponseException) {
            if (e.statusCode == 403 || e.statusCode == 404) false else throw e
        }
    }

    /**
     * Creates a file in [folderId] and returns its id.
     */
    fun createFile(drive: Drive, folderId: String, name: String, data: ByteArray): String {
        val metadata = com.google.api.services.drive.model.File().apply {
            this.name = name
            parents = listOf(folderId)
        }

        return drive.files()
            .create(metadata, ByteArrayContent(XLSX_MIME_TYPE, data))
            .setFields("id")
            .execute()
            .id
    }

    /**
     * Replaces the contents of an existing file. Drive keeps the previous contents in the file's version history.
     */
    fun updateFile(drive: Drive, fileId: String, name: String, data: ByteArray) {
        // Setting the name also renames a dated copy from an older version to the single backup file name.
        val metadata = com.google.api.services.drive.model.File().apply { this.name = name }
        drive.files()
            .update(fileId, metadata, ByteArrayContent(XLSX_MIME_TYPE, data))
            .setFields("id")
            .execute()
    }

    private const val XLSX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

}