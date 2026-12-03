package core

import com.google.auth.oauth2.AccessToken
import com.google.auth.oauth2.GoogleCredentials
import core.external.google.BackupStore
import core.job.BackupJob
import core.models.Result
import core.models.dto.GoogleDriveConfigDto
import core.models.dto.NoteDto
import core.models.dto.PasswordDto
import core.security.SecurityContext
import core.service.ExcelExportService
import kotlinx.coroutines.runBlocking
import org.apache.poi.ss.usermodel.WorkbookFactory
import org.slf4j.LoggerFactory
import repository.google.impl.GoogleDriveConfigRepositoryImpl
import testutil.TestVault
import java.io.ByteArrayInputStream
import java.util.*
import kotlin.test.*

/**
 * In-memory stand-in for Google Drive.
 */
private class FakeDrive : BackupStore {
    val folders = mutableSetOf<String>()
    val files = mutableMapOf<String, Pair<String, ByteArray>>() // id -> (folder, contents)
    var creates = 0
    var updates = 0

    override fun isFolderAccessible(folderId: String) = folderId in folders
    override fun createFolder(name: String, shareWith: String) = "folder-${UUID.randomUUID()}".also { folders += it }
    override fun restrictFolderAccess(folderId: String, email: String) = emptyList<String>()
    override fun isFileInFolder(fileId: String, folderId: String) = files[fileId]?.first == folderId
    override fun createFile(folderId: String, name: String, data: ByteArray): String {
        creates++
        return "file-${UUID.randomUUID()}".also { files[it] = folderId to data }
    }

    override fun updateFile(fileId: String, name: String, data: ByteArray) {
        updates++
        files[fileId] = files.getValue(fileId).first to data
    }
}

class BackupSyncTest {

    private val master = "Master-Pass-1"

    private class Setup(val vault: TestVault, val drive: FakeDrive, val job: BackupJob, val userId: UUID)

    private suspend fun setup(): Setup {
        val vault = TestVault()
        val userId = vault.createUser()
        vault.signIn(userId)
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master))
        SecurityContext.setGoogleCredential(GoogleCredentials.create(AccessToken("test", null)))

        val configs = GoogleDriveConfigRepositoryImpl(vault.db, LoggerFactory.getLogger("test"))
        configs.save(GoogleDriveConfigDto(SecurityContext.authenticatedUser!!, configFile = "{}".toByteArray()))
        configs.updateShareEmail(userId, "me@example.com")

        val drive = FakeDrive()
        val export = ExcelExportService(vault.passwords, vault.cards, vault.notes, vault.appState, vault.mapper)
        val job = BackupJob(vault.users, configs, export, vault.appState, storeFactory = { drive }, notify = { _, _ -> })
        return Setup(vault, drive, job, userId)
    }

    private suspend fun Setup.addPassword(name: String) {
        vault.passwords.save(
            PasswordDto("bob", null, vault.mapper.encrypt("pw-$name"), vault.mapper.encrypt(name), null, null, null,
                SecurityContext.authenticatedUser!!)
        )
    }

    private fun Setup.backupRows(sheet: String): Int {
        val data = drive.files.values.single().second
        WorkbookFactory.create(ByteArrayInputStream(data), master).use { return it.getSheet(sheet).lastRowNum }
    }

    @Test
    fun `one file is created, then updated in place, and skipped when nothing changed`(): Unit = runBlocking {
        val s = setup()
        s.addPassword("Mail")

        assertEquals("Backup file created.", (s.job.start() as Result.Success).data)
        assertEquals(1, s.drive.files.size)
        val fileId = s.drive.files.keys.single()

        assertEquals("Backup is already up to date.", (s.job.start() as Result.Success).data)
        assertEquals(0, s.drive.updates)

        s.addPassword("Bank")
        assertEquals("Backup synced.", (s.job.start() as Result.Success).data)
        assertEquals(1, s.drive.creates)
        assertEquals(1, s.drive.updates)
        assertEquals(setOf(fileId), s.drive.files.keys)
        assertEquals(2, s.backupRows("Passwords"))
    }

    @Test
    fun `backup mirrors deletions and new notes`(): Unit = runBlocking {
        val s = setup()
        s.addPassword("Mail")
        s.addPassword("Bank")
        s.job.start()
        assertEquals(2, s.backupRows("Passwords"))

        val mail = (s.vault.passwords.findAllByUserId(s.userId) as Result.Success).data
            .first { s.vault.mapper.toView(it).name == "Mail" }
        s.vault.passwords.delete(mail.id.value, "t")
        s.vault.notes.save(NoteDto(SecurityContext.authenticatedUser!!, s.vault.mapper.encrypt("Wifi"), s.vault.mapper.encrypt("pass")))
        s.job.start()

        assertEquals(1, s.drive.files.size)
        assertEquals(1, s.backupRows("Passwords"))
        assertEquals(1, s.backupRows("Notes"))
    }

    @Test
    fun `a backup file deleted from Drive is recreated`(): Unit = runBlocking {
        val s = setup()
        s.addPassword("Mail")
        s.job.start()
        val first = s.drive.files.keys.single()

        s.drive.files.clear()
        assertEquals("Backup file created.", (s.job.start() as Result.Success).data)
        val second = s.drive.files.keys.single()
        assertNotEquals(first, second)

        // The new file id was saved, so the next unchanged run is a no-op.
        assertEquals("Backup is already up to date.", (s.job.start() as Result.Success).data)
        assertEquals(2, s.drive.creates)
    }

    @Test
    fun `backup waits for a confirmed share email`(): Unit = runBlocking {
        val vault = TestVault()
        val userId = vault.createUser()
        vault.signIn(userId)
        vault.auth.setMasterPassword(master)
        SecurityContext.setGoogleCredential(GoogleCredentials.create(AccessToken("test", null)))
        val configs = GoogleDriveConfigRepositoryImpl(vault.db, LoggerFactory.getLogger("test"))
        configs.save(GoogleDriveConfigDto(SecurityContext.authenticatedUser!!, configFile = "{}".toByteArray()))
        vault.passwords.save(PasswordDto(null, null, vault.mapper.encrypt("p"), vault.mapper.encrypt("x"), null, null, null,
            SecurityContext.authenticatedUser!!))

        val drive = FakeDrive()
        val job = BackupJob(vault.users, configs,
            ExcelExportService(vault.passwords, vault.cards, vault.notes, vault.appState, vault.mapper),
            vault.appState, storeFactory = { drive }, notify = { _, _ -> })

        assertIs<Result.Error>(job.start())
        assertTrue(drive.files.isEmpty())
    }

}
