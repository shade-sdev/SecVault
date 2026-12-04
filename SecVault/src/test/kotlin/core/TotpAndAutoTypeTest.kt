package core

import core.autotype.*
import core.models.view.PasswordView
import core.security.Totp
import java.time.LocalDateTime
import java.util.*
import kotlin.test.*

class TotpAndAutoTypeTest {

    // RFC 6238, Appendix B: seeds are ASCII "1234567890..." of 20/32/64 bytes, 8 digits.
    private fun seed(length: Int) = "1234567890".repeat(7).take(length).toByteArray()

    @Test
    fun `RFC 6238 test vectors`() {
        val sha1 = Totp.Config(seed(20), digits = 8)
        val sha256 = Totp.Config(seed(32), digits = 8, algorithm = "SHA256")
        val sha512 = Totp.Config(seed(64), digits = 8, algorithm = "SHA512")
        assertEquals("94287082", Totp.code(sha1, 59_000))
        assertEquals("46119246", Totp.code(sha256, 59_000))
        assertEquals("90693936", Totp.code(sha512, 59_000))
        assertEquals("07081804", Totp.code(sha1, 1111111109_000))
        assertEquals("68084774", Totp.code(sha256, 1111111109_000))
        assertEquals("25091201", Totp.code(sha512, 1111111109_000))
        assertEquals("65353130", Totp.code(sha1, 20000000000_000))
        assertEquals(1, Totp.secondsRemaining(sha1, 59_000))
    }

    @Test
    fun `secrets and otpauth links are parsed`() {
        val plain = Totp.parse("jbsw y3dp ehpk 3pxp")!!
        assertContentEquals(byteArrayOf(72, 101, 108, 108, 111, 33, -34, -83, -66, -17), plain.secret)
        assertEquals(6, plain.digits)

        val uri = Totp.parse("otpauth://totp/GitHub:ali?secret=JBSWY3DPEHPK3PXP&issuer=GitHub&digits=8&period=60&algorithm=SHA256")!!
        assertEquals(8, uri.digits)
        assertEquals(60, uri.period)
        assertEquals("SHA256", uri.algorithm)
        assertEquals("GitHub", uri.issuer)
        assertEquals("ali", uri.account)
        assertEquals(8, Totp.code(uri).length)

        assertNull(Totp.parse("not a secret!"))
        assertNull(Totp.parse("ABC")) // too short
        assertNull(Totp.parse("otpauth://hotp/x?secret=JBSWY3DPEHPK3PXP"))
    }

    private fun entry(name: String, website: String = "", username: String = "ali", email: String = "", totp: String = "", autoType: String = "") =
        PasswordView(UUID.randomUUID(), name, username, email, "p@ss{w}", website, "", "", totp, autoType, false, LocalDateTime.now(), LocalDateTime.now())

    private class FakeTyper : Typer {
        val log = StringBuilder()
        override fun type(text: String) { log.append(text) }
        override fun press(key: AutoTypeSequence.Key) { log.append("<${key.name}>") }
    }

    @Test
    fun `sequences parse and type the right keys`() {
        val steps = AutoTypeSequence.parse("{USERNAME}{TAB 2}{password}{DELAY 10}{{}x{}}{ENTER}").getOrThrow()
        assertEquals(AutoTypeSequence.Step.Press(AutoTypeSequence.Key.TAB, 2), steps[1])
        assertEquals(AutoTypeSequence.Step.Delay(10), steps[3])
        assertEquals(AutoTypeSequence.Step.Text("{x}"), steps[4])
        assertTrue(AutoTypeSequence.parse("{BOGUS}").isFailure)
        assertTrue(AutoTypeSequence.parse("{USERNAME").isFailure)

        val typer = FakeTyper()
        val service = AutoTypeService(passwordRepository = Fakes.noPasswords, vaultMapper = Fakes.mapper, appState = AppState(),
            desktop = null, typer = typer)
        service.execute(entry("GitHub"))
        assertEquals("ali<TAB>p@ss{w}<ENTER>", typer.log.toString())

        val custom = FakeTyper()
        AutoTypeService(Fakes.noPasswords, Fakes.mapper, AppState(), null, custom)
            .execute(entry("Bank", username = "", email = "a@b.c", totp = "JBSWY3DPEHPK3PXP", autoType = "{USERNAME}{ENTER}{TOTP}{ENTER}"))
        assertTrue(Regex("""a@b\.c<ENTER>\d{6}<ENTER>""").matches(custom.log.toString()), custom.log.toString())
    }

    @Test
    fun `window titles match logins by domain then name`() {
        val github = entry("GitHub", website = "https://www.github.com/login")
        val mail = entry("Gmail", website = "mail.google.com")
        val steam = entry("Steam")
        val all = listOf(github, mail, steam)

        assertEquals(listOf(github), AutoTypeMatcher.match("Sign in to GitHub · GitHub - Google Chrome", all))
        assertEquals(listOf(mail), AutoTypeMatcher.match("mail.google.com - Inbox", all))
        assertEquals(listOf(steam), AutoTypeMatcher.match("Steam Login", all))
        assertTrue(AutoTypeMatcher.match("Untitled - Notepad", all).isEmpty())
        assertEquals("github.com", AutoTypeMatcher.host("https://www.github.com/login"))
    }

}

/** Minimal stand-ins for services Auto-Type needs but these tests don't exercise. */
object Fakes {
    val mapper = core.service.VaultMapper(AppState())
    val noPasswords = object : repository.password.PasswordRepository {
        override suspend fun findById(id: UUID, includeDeleted: Boolean) = core.models.Result.Error("none")
        override suspend fun findAllByUserId(userId: UUID, includeDeleted: Boolean) =
            core.models.Result.Success(emptyList<repository.password.Password>())
        override suspend fun save(password: core.models.dto.PasswordDto) = core.models.Result.Success(true)
        override suspend fun update(id: UUID, user: String, password: core.models.dto.PasswordDto) = core.models.Result.Success(true)
        override suspend fun favorite(id: UUID, user: String) = core.models.Result.Success(true)
        override suspend fun delete(id: UUID, user: String) = core.models.Result.Success(true)
        override suspend fun restore(id: UUID, user: String) = core.models.Result.Success(true)
        override suspend fun purge(id: UUID) = core.models.Result.Success(true)
        override suspend fun findFirstEncryptedField(userId: UUID) = core.models.Result.Success<String?>(null)
        override suspend fun findHistory(id: UUID) = core.models.Result.Success(emptyList<repository.password.PasswordHistory>())
        override suspend fun clearHistory(id: UUID) = core.models.Result.Success(true)
        override suspend fun restoreVersion(id: UUID, historyId: UUID, user: String) = core.models.Result.Success(true)
    }
}
