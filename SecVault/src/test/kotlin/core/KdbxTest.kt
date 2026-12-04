package core

import core.models.view.CreditCardView
import core.models.view.CustomField
import core.models.view.NoteView
import core.models.view.PasswordView
import core.models.view.SshAgentSettings
import core.service.KdbxMapping
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

class KdbxTest {

    private val time = LocalDateTime.of(2026, 3, 4, 10, 15, 30)

    private fun login(name: String, group: String = "", vararg tags: String) = PasswordView(
        id = UUID.randomUUID(), name = name, username = "alice", email = "alice@example.com", password = "pässwörd \"1\"",
        website = "https://example.com", websiteIcon = "", category = "SOCIAL_MEDIA", totp = "JBSW Y3DP EHPK 3PXP",
        autoType = "{USERNAME}{TAB}{PASSWORD}{ENTER}", favorite = true, created = time, updated = time.plusDays(1),
        notes = "line 1\nline 2", expires = LocalDate.of(2027, 1, 31),
        customFields = listOf(CustomField("PIN", "1234", protected = true), CustomField("Account", "42")),
        group = group, tags = tags.toList(), icon = "server",
        sshAgent = SshAgentSettings(attachment = "id_ed25519", lifetimeSeconds = 3600)
    )

    @Test
    fun `round trip keeps logins, groups, attachments, cards and notes`() {
        val content = KdbxMapping.Content(
            logins = listOf(
                KdbxMapping.Login(login("Prod DB", "Work/Servers", "db", "prod"), listOf("id_ed25519" to "KEY DATA".toByteArray())),
                KdbxMapping.Login(login("Top level")),
            ),
            cards = listOf(
                CreditCardView(UUID.randomUUID(), "Visa", UUID.randomUUID(), "Alice", "4111111111111111", "123", "9876",
                    "12/29", "card note", favorite = false, created = time, updated = time)
            ),
            notes = listOf(NoteView(UUID.randomUUID(), "Recovery", "**codes** 1 2 3", favorite = true, created = time, updated = time)),
        )

        val bytes = KdbxMapping.encode(KdbxMapping.build(content, KdbxMapping.credentials("export password", null)))
        assertTrue(bytes.size > 100)

        val back = KdbxMapping.read(KdbxMapping.decode(bytes, KdbxMapping.credentials("export password", null)))
        assertEquals(2, back.logins.size)
        val prod = back.logins.single { it.view.name == "Prod DB" }
        val v = prod.view
        assertEquals("Work/Servers", v.group)
        assertEquals(listOf("db", "prod"), v.tags)
        assertEquals("server", v.icon)
        assertEquals("alice", v.username)
        assertEquals("alice@example.com", v.email)
        assertEquals("pässwörd \"1\"", v.password)
        assertEquals("https://example.com", v.website)
        assertEquals("line 1\nline 2", v.notes)
        assertTrue(v.totp.startsWith("otpauth://totp/") && "secret=JBSWY3DPEHPK3PXP" in v.totp, v.totp)
        assertEquals("{USERNAME}{TAB}{PASSWORD}{ENTER}", v.autoType)
        assertEquals(LocalDate.of(2027, 1, 31), v.expires)
        assertEquals(listOf(CustomField("PIN", "1234", true), CustomField("Account", "42", false)), v.customFields)
        assertEquals("SOCIAL_MEDIA", v.category)
        assertTrue(v.favorite)
        assertEquals(time, v.created)
        assertEquals(SshAgentSettings(attachment = "id_ed25519", lifetimeSeconds = 3600), v.sshAgent)
        assertEquals(listOf("id_ed25519"), prod.attachments.map { it.first })
        assertEquals("KEY DATA", prod.attachments.single().second.toString(Charsets.UTF_8))

        assertEquals("", back.logins.single { it.view.name == "Top level" }.view.group)

        val card = back.cards.single()
        assertEquals("4111111111111111", card.number)
        assertEquals("123", card.cvc)
        assertEquals("9876", card.pin)
        assertEquals("12/29", card.expiryDate)
        assertEquals("Alice", card.ownerName)

        val note = back.notes.single()
        assertEquals("Recovery", note.title)
        assertEquals("**codes** 1 2 3", note.content)
        assertTrue(note.favorite)
    }

    @Test
    fun `wrong password and key files are rejected`() {
        val keyFile = ByteArray(64) { it.toByte() }
        val bytes = KdbxMapping.encode(
            KdbxMapping.build(KdbxMapping.Content(logins = listOf(KdbxMapping.Login(login("A")))), KdbxMapping.credentials("pw", keyFile))
        )
        assertFails { KdbxMapping.decode(bytes, KdbxMapping.credentials("wrong", keyFile)) }
        assertFails { KdbxMapping.decode(bytes, KdbxMapping.credentials("pw", null)) }
        assertEquals("A", KdbxMapping.read(KdbxMapping.decode(bytes, KdbxMapping.credentials("pw", keyFile))).logins.single().view.name)
    }
}
