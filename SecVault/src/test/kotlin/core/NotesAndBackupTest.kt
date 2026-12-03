package core

import core.models.Result
import core.models.dto.NoteDto
import core.models.dto.PasswordDto
import core.security.SecurityContext
import core.service.ExcelExportService
import core.service.ExcelImportService
import kotlinx.coroutines.runBlocking
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import testutil.TestVault
import java.io.ByteArrayInputStream
import kotlin.test.*

class NotesAndBackupTest {

    private suspend fun unlockedVault(): Pair<TestVault, java.util.UUID> {
        val vault = TestVault()
        val userId = vault.createUser()
        vault.signIn(userId)
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword("Master-Pass-1"))
        return vault to userId
    }

    @Test
    fun `notes are stored encrypted, can be favorited and deleted`(): Unit = runBlocking {
        val (vault, userId) = unlockedVault()
        val user = SecurityContext.authenticatedUser!!

        vault.notes.save(NoteDto(user, vault.mapper.encrypt("Wifi"), vault.mapper.encrypt("**ssid** home / pass 1234")))
        val stored = (vault.notes.findAllByUserId(userId) as Result.Success).data.single()
        assertNotEquals("Wifi", stored.title)

        val view = vault.mapper.toView(stored)
        assertEquals("Wifi", view.title)
        assertEquals("ssid home / pass 1234", view.preview)

        vault.notes.favorite(view.id, "t")
        assertTrue((vault.notes.findById(view.id) as Result.Success).data.favorite)

        vault.notes.delete(view.id, "t")
        assertTrue((vault.notes.findAllByUserId(userId) as Result.Success).data.isEmpty())
        assertIs<Result.Error>(vault.notes.findById(view.id))
        assertEquals(1, (vault.notes.findAllByUserId(userId, includeDeleted = true) as Result.Success).data.size)
    }

    @Test
    fun `deleted passwords are hidden from the list`(): Unit = runBlocking {
        val (vault, userId) = unlockedVault()
        val user = SecurityContext.authenticatedUser!!
        vault.passwords.save(PasswordDto(null, null, vault.mapper.encrypt("p"), vault.mapper.encrypt("Site"), null, null, null, user))
        val id = (vault.passwords.findAllByUserId(userId) as Result.Success).data.single().id.value

        assertIs<Result.Success<Boolean>>(vault.passwords.delete(id, "t"))
        assertTrue((vault.passwords.findAllByUserId(userId) as Result.Success).data.isEmpty())
        assertIs<Result.Error>(vault.passwords.update(java.util.UUID.randomUUID(), "t",
            PasswordDto(null, null, "x", "x", null, null, null, user)))
    }

    @Test
    fun `backup is password protected, round trips, and re-import skips duplicates`(): Unit = runBlocking {
        val (vault, userId) = unlockedVault()
        val user = SecurityContext.authenticatedUser!!
        val longPassword = "p".repeat(400) // longer than the old 255-character column limit
        vault.passwords.save(PasswordDto("bob", "bob@example.com", vault.mapper.encrypt(longPassword),
            vault.mapper.encrypt("Mail"), null, null, null, user))
        vault.notes.save(NoteDto(user, vault.mapper.encrypt("Note"), vault.mapper.encrypt("body")))

        val export = ExcelExportService(vault.passwords, vault.cards, vault.notes, vault.appState, vault.mapper).exportExcel()
        val bytes = (export as Result.Success).data.data
        assertFails { XSSFWorkbook(ByteArrayInputStream(bytes)) }
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("bob@example.com"))

        val importer = ExcelImportService(vault.appState, vault.mapper, vault.db)
        val summary = (importer.importExcel(bytes) as Result.Success).data
        assertEquals(0, summary.imported)
        assertEquals(2, summary.skippedDuplicates)

        // A fresh vault with the same master password imports everything.
        val other = TestVault()
        val otherUser = other.createUser()
        other.signIn(otherUser)
        other.auth.setMasterPassword("Master-Pass-1")
        val imported = (ExcelImportService(other.appState, other.mapper, other.db).importExcel(bytes) as Result.Success).data
        assertEquals(2, imported.imported)
        val password = (other.passwords.findAllByUserId(otherUser) as Result.Success).data.single()
        assertEquals(longPassword, other.mapper.toView(password).password)
        assertEquals("Note", other.mapper.toView((other.notes.findAllByUserId(otherUser) as Result.Success).data.single()).title)
    }

    @Test
    fun `import with the wrong master password is refused`(): Unit = runBlocking {
        val (vault, _) = unlockedVault()
        val bytes = (ExcelExportService(vault.passwords, vault.cards, vault.notes, vault.appState, vault.mapper)
            .exportExcel() as Result.Success).data.data

        val other = TestVault()
        other.signIn(other.createUser())
        other.auth.setMasterPassword("Different-Pass-2")
        val result = ExcelImportService(other.appState, other.mapper, other.db).importExcel(bytes)
        assertIs<Result.Error>(result)
    }

}
