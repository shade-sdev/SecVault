package core

import core.models.Result
import core.models.dto.CreditCardDto
import core.models.dto.NoteDto
import core.models.dto.PasswordDto
import core.models.view.CreditCardView
import core.security.MasterPasswordManager
import core.security.PasswordGenerator
import core.security.SecurityContext
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.transactions.transaction
import repository.password.Password
import testutil.TestVault
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.*
import kotlin.test.*

class VaultFeaturesTest {

    private suspend fun unlocked(master: String = "Master-Pass-1"): Pair<TestVault, UUID> {
        val vault = TestVault()
        val userId = vault.createUser()
        vault.signIn(userId)
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master))
        return vault to userId
    }

    @Test
    fun `generator honours length and includes every selected character type`() {
        repeat(50) {
            val password = PasswordGenerator.generate(PasswordGenerator.Options(length = 16))
            assertEquals(16, password.length)
            assertTrue(password.any { it.isLowerCase() })
            assertTrue(password.any { it.isUpperCase() })
            assertTrue(password.any { it.isDigit() })
            assertTrue(password.any { !it.isLetterOrDigit() })
        }
        val digitsOnly = PasswordGenerator.generate(PasswordGenerator.Options(length = 12, lowercase = false, uppercase = false, symbols = false))
        assertTrue(digitsOnly.all { it.isDigit() })
        val noAmbiguous = PasswordGenerator.generate(PasswordGenerator.Options(length = 64, avoidAmbiguous = true))
        assertTrue(noAmbiguous.none { it in "0Oo1lI|" })
        assertEquals(PasswordGenerator.MIN_LENGTH, PasswordGenerator.generate(PasswordGenerator.Options(length = 2)).length)
        assertNotEquals(PasswordGenerator.generate(), PasswordGenerator.generate())
    }

    @Test
    fun `changing the master password re-encrypts everything`(): Unit = runBlocking {
        val (vault, userId) = unlocked("Old-Master-1")
        val user = SecurityContext.authenticatedUser!!
        vault.passwords.save(PasswordDto(vault.mapper.encryptOptional("bob"), null, vault.mapper.encrypt("hunter2"),
            vault.mapper.encrypt("Mail"), null, null, null, user))
        vault.cards.save(CreditCardDto(user, vault.mapper.encrypt("Bank"), user, vault.mapper.encrypt("4111111111111111"),
            vault.mapper.encrypt("123"), null, vault.mapper.encrypt("12/30"), vault.mapper.encryptOptional("note")))
        vault.notes.save(NoteDto(user, vault.mapper.encrypt("Wifi"), vault.mapper.encrypt("secret")))
        val before = transaction(vault.db) { Password.all().first().password }

        assertIs<Result.Error>(vault.auth.changeMasterPassword("wrong", "New-Master-2"))
        assertIs<Result.Error>(vault.auth.changeMasterPassword("Old-Master-1", "short"))
        assertIs<Result.Success<String>>(vault.auth.changeMasterPassword("Old-Master-1", "New-Master-2"))

        assertNotEquals(before, transaction(vault.db) { Password.all().first().password })
        assertEquals("hunter2", vault.mapper.toView((vault.passwords.findAllByUserId(userId) as Result.Success).data.single()).password)
        assertEquals("4111111111111111", vault.mapper.toView((vault.cards.findAllByUserId(userId) as Result.Success).data.single()).number)
        assertEquals("secret", vault.mapper.toView((vault.notes.findAllByUserId(userId) as Result.Success).data.single()).content)

        vault.appState.clearMasterPassword()
        assertIs<Result.Error>(vault.auth.setMasterPassword("Old-Master-1"))
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword("New-Master-2"))
        assertEquals("hunter2", vault.mapper.toView((vault.passwords.findAllByUserId(userId) as Result.Success).data.single()).password)
    }

    @Test
    fun `deleted entries can be restored or removed for good`(): Unit = runBlocking {
        val (vault, userId) = unlocked()
        val user = SecurityContext.authenticatedUser!!
        vault.notes.save(NoteDto(user, vault.mapper.encrypt("A"), vault.mapper.encrypt("a")))
        vault.notes.save(NoteDto(user, vault.mapper.encrypt("B"), vault.mapper.encrypt("b")))
        val (a, b) = (vault.notes.findAllByUserId(userId) as Result.Success).data.map { it.id.value }

        vault.notes.delete(a, "t")
        vault.notes.delete(b, "t")
        assertTrue((vault.notes.findAllByUserId(userId) as Result.Success).data.isEmpty())
        assertIs<Result.Success<*>>(vault.notes.findById(a, includeDeleted = true))

        vault.notes.restore(a, "t")
        assertEquals(listOf(a), (vault.notes.findAllByUserId(userId) as Result.Success).data.map { it.id.value })

        vault.notes.purge(b)
        assertIs<Result.Error>(vault.notes.findById(b, includeDeleted = true))
        assertEquals(1, (vault.notes.findAllByUserId(userId, includeDeleted = true) as Result.Success).data.size)
    }

    @Test
    fun `cards past their expiry month are flagged`() {
        fun card(expiry: String) = CreditCardView(UUID.randomUUID(), "x", UUID.randomUUID(), "o", "4111111111111111",
            "", "", expiry, "", false, LocalDateTime.now(), LocalDateTime.now())
        val fmt = DateTimeFormatter.ofPattern("MM/yy")
        assertTrue(card(YearMonth.now().minusMonths(1).format(fmt)).isExpired)
        assertFalse(card(YearMonth.now().format(fmt)).isExpired)
        assertFalse(card(YearMonth.now().plusYears(2).format(fmt)).isExpired)
        assertFalse(card("garbage").isExpired)
    }

}
