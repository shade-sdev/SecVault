package core

import core.models.Result
import core.models.dto.PasswordDto
import core.models.view.CustomField
import core.models.view.NoteView
import core.models.view.PasswordView
import core.models.view.SshAgentSettings
import core.security.Passkey
import core.service.EntryClone
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import repository.password.Password
import repository.password.PasswordHistory
import testutil.TestVault
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.*
import kotlin.test.*

class CloneAndBulkTest {

    private val time = LocalDateTime.of(2026, 1, 2, 3, 4)

    @Test
    fun `login clone keeps the shared parts and drops the account's own`() {
        val source = PasswordView(
            id = UUID.randomUUID(), name = "Facebook", username = "alice", email = "alice@example.com", password = "secret",
            website = "https://facebook.com", websiteIcon = "icon", category = "SOCIAL_MEDIA", totp = "JBSWY3DPEHPK3PXP",
            autoType = "{USERNAME}{TAB}{PASSWORD}{ENTER}", favorite = true, created = time, updated = time,
            notes = "recovery codes", expires = LocalDate.of(2027, 1, 1),
            customFields = listOf(CustomField("Region", "EU"), CustomField("PIN", "1234", protected = true)) +
                    Passkey.toFields(Passkey("cred", "facebook.com", "alice", "handle", "pem")),
            group = "Social/Meta", tags = listOf("social", "2fa"), icon = "people",
            sshAgent = SshAgentSettings(attachment = "id_ed25519")
        )
        val clone = EntryClone.login(source, now = time.plusDays(1))

        assertNotEquals(source.id, clone.id)
        assertEquals("Facebook", clone.name)
        assertEquals("https://facebook.com", clone.website)
        assertEquals("Social/Meta", clone.group)
        assertEquals(listOf("social", "2fa"), clone.tags)
        assertEquals("people", clone.icon)
        assertEquals("SOCIAL_MEDIA", clone.category)
        assertEquals("{USERNAME}{TAB}{PASSWORD}{ENTER}", clone.autoType)
        assertEquals(listOf(CustomField("Region", "EU"), CustomField("PIN", "", protected = true)), clone.customFields)
        listOf(clone.username, clone.email, clone.password, clone.totp, clone.notes).forEach { assertEquals("", it) }
        assertNull(clone.expires)
        assertNull(clone.sshAgent)
        assertFalse(clone.favorite)
        assertEquals(time.plusDays(1), clone.created)
    }

    @Test
    fun `note clone is a titled copy`() {
        val note = NoteView(UUID.randomUUID(), "Template", "**body**", favorite = true, created = time, updated = time)
        val clone = EntryClone.note(note)
        assertEquals("Template (copy)", clone.title)
        assertEquals("**body**", clone.content)
        assertFalse(clone.favorite)
        assertNotEquals(note.id, clone.id)
    }

    @Test
    fun `organize changes group and tags without adding history`(): Unit = runBlocking {
        val vault = TestVault()
        val userId = vault.createUser()
        vault.signIn(userId)
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword("Correct-Horse-1"))
        val user = core.security.SecurityContext.authenticatedUser!!
        vault.passwords.save(
            PasswordDto(
                userName = vault.mapper.encryptOptional("bob"), email = null, password = vault.mapper.encrypt("pw"),
                name = vault.mapper.encrypt("Mail"), website = null, icon = null, passwordCategory = null, user = user,
                groupPath = vault.mapper.encryptOptional("Old"), tags = vault.mapper.encryptOptional("a")
            )
        )
        val id = transaction(vault.db) { Password.all().single().id.value }

        assertIs<Result.Success<Boolean>>(vault.passwords.organize(id, vault.mapper.encrypt("Work/Mail"), null, "t"))
        var view = vault.mapper.toView(transaction(vault.db) { Password.findById(id)!! })
        assertEquals("Work/Mail", view.group)
        assertEquals(listOf("a"), view.tags)

        assertIs<Result.Success<Boolean>>(vault.passwords.organize(id, "", vault.mapper.encrypt("a, b"), "t"))
        view = vault.mapper.toView(transaction(vault.db) { Password.findById(id)!! })
        assertEquals("", view.group)
        assertEquals(listOf("a", "b"), view.tags)
        assertEquals("pw", view.password)
        assertEquals(0L, transaction(vault.db) { PasswordHistory.all().count() })
    }
}
