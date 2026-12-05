package core

import core.models.EntryIcon
import core.models.PasswordCategory
import core.models.Result
import core.service.ExcelImportService
import core.service.PassWraithImport
import core.service.PassWraithImport.Row
import core.service.SiteClassifier
import kotlinx.coroutines.runBlocking
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import repository.password.Password
import testutil.TestVault
import java.io.ByteArrayOutputStream
import kotlin.test.*

class PassWraithImportTest {

    @Test
    fun `recognises the PassWraith header`() {
        assertTrue(PassWraithImport.matches(listOf("Username", "Password", "Websitename", "URL", "Notes", "", "")))
        assertTrue(PassWraithImport.matches(listOf("url", "WEBSITENAME", "password", "username")))
        assertFalse(PassWraithImport.matches(listOf("Name", "Username", "Password", "Website")))
    }

    @Test
    fun `email usernames go to Email and known sites get a group, tags, icon and category`() {
        val login = PassWraithImport.toLogin(Row("Alice@Example.com", "pw", "Gmail", "https://mail.google.com/", ""))!!
        assertEquals("", login.username)
        assertEquals("alice@example.com", login.email)
        assertEquals("Gmail", login.name)
        assertEquals("Email", login.group)
        assertEquals(EntryIcon.EMAIL, login.icon)
        assertEquals(PasswordCategory.EMAIL, login.category)
        assertEquals(listOf("passwraith"), login.tags)
        assertEquals("https://mail.google.com/", login.website)

        val steam = PassWraithImport.toLogin(Row("gamer42", "pw", "Steam", "store.steampowered.com", ""))!!
        assertEquals("gamer42", steam.username)
        assertEquals("", steam.email)
        assertEquals("https://store.steampowered.com", steam.website)
        assertEquals("Gaming", steam.group)
        assertEquals(EntryIcon.GAME, steam.icon)
    }

    @Test
    fun `fills missing urls, fixes spelling and keeps junk url text in the notes`() {
        val insta = PassWraithImport.toLogin(Row("me", "pw", "instagram", "", ""))!!
        assertEquals("Instagram", insta.name)
        assertEquals("https://www.instagram.com", insta.website)
        assertEquals("Social", insta.group)

        val outlook = PassWraithImport.toLogin(Row("me@outlook.com", "pw", "Outlook", "pass key", "old note"))!!
        assertEquals("https://outlook.live.com", outlook.website)
        assertEquals("old note\nFrom the URL field: pass key", outlook.notes)

        val bank = PassWraithImport.toLogin(Row("123", "", "SBM Internet Banking", "ebmu.sbmgroup.mu", ""))!!
        assertEquals("SBM Internet Banking", bank.name)
        assertEquals("Finance", bank.group)
        assertEquals(EntryIcon.BANK, bank.icon)
        assertEquals(listOf("banking", "passwraith", "no-password"), bank.tags)
    }

    @Test
    fun `unknown sites keep their name and get only the import tag`() {
        val login = PassWraithImport.toLogin(Row("me", "pw", "Korek app", "", ""))!!
        assertEquals("Korek app", login.name)
        assertEquals("", login.group)
        assertNull(login.icon)
        assertEquals(listOf("passwraith"), login.tags)

        val web = PassWraithImport.toLogin(Row("me", "pw", "", "https://unknown-site.io/login", ""))!!
        assertEquals("unknown-site.io", web.name)
        assertEquals(EntryIcon.WEB, web.icon)

        assertNull(PassWraithImport.toLogin(Row("", "", "", "", "")))
    }

    @Test
    fun `classifier matches whole words and host labels only`() {
        assertEquals("", SiteClassifier.classify("Booking notes", "").group) // "ing" is a bank keyword, not in "Booking"
        assertEquals("Travel", SiteClassifier.classify("Booking.com", "").group)
        assertEquals("Gaming", SiteClassifier.classify("E.A Games / Ubisoft", "").group)
        assertEquals("Education", SiteClassifier.classify("Portal", "https://moodle.uom.ac.mu").group)
        assertEquals("Development", SiteClassifier.classify("AWS console", "").group)
        assertFalse(SiteClassifier.looksLikeUrl("verification code"))
        assertFalse(SiteClassifier.looksLikeUrl("\\"))
        assertTrue(SiteClassifier.looksLikeUrl("sbm.com"))
    }

    @Test
    fun `excel import reads a PassWraith workbook and skips duplicates`(): Unit = runBlocking {
        val vault = TestVault()
        vault.signIn(vault.createUser())
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword("Correct-Horse-1"))

        val bytes = ByteArrayOutputStream().also { out ->
            XSSFWorkbook().use { wb ->
                val sheet = wb.createSheet("PassCrypt20231205T200932")
                listOf(
                    listOf("Username", "Password", "Websitename", "URL", "Notes"),
                    listOf("alice@example.com", "s3cret", "Facebook", "https://www.facebook.com/", ""),
                    listOf("alice", "", "Steam", "", "no password here"),
                    listOf("", "", "", "", ""),
                ).forEachIndexed { i, values -> sheet.createRow(i).apply { values.forEachIndexed { c, v -> if (v.isNotEmpty()) createCell(c).setCellValue(v) } } }
                sheet.createRow(5).createCell(1).setCellValue(1234.0) // numeric password, no name
                wb.write(out)
            }
        }.toByteArray()

        val importer = ExcelImportService(vault.appState, vault.mapper, vault.db)
        val first = assertIs<Result.Success<ExcelImportService.ImportSummary>>(importer.importExcel(bytes)).data
        assertEquals(3, first.imported)
        val views = transaction(vault.db) { Password.all().map(vault.mapper::toView) }
        val fb = views.single { it.name == "Facebook" }
        assertEquals("alice@example.com", fb.email)
        assertEquals("s3cret", fb.password)
        assertEquals("Social", fb.group)
        assertEquals("chat", fb.icon)
        assertEquals("SOCIAL_MEDIA", fb.category)
        assertEquals("1234", views.single { it.name == "Imported login" }.password)
        assertTrue("no-password" in views.single { it.name == "Steam" }.tags)

        val again = assertIs<Result.Success<ExcelImportService.ImportSummary>>(importer.importExcel(bytes)).data
        assertEquals(0, again.imported)
        assertEquals(3, again.skippedDuplicates)
    }
}
