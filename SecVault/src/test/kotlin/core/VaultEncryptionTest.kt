package core

import core.models.Result
import core.security.EncryptionMigrationService
import core.security.MasterPasswordManager
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import repository.creditcard.CreditCard
import repository.password.Password
import repository.user.User
import testutil.TestVault
import kotlin.test.*

class VaultEncryptionTest {

    private val master = "Correct-Horse-1"

    @Test
    fun `encrypt and decrypt round trip, wrong key fails`() {
        val key = MasterPasswordManager.deriveKey(master.toCharArray(), MasterPasswordManager.generateSalt(), 1_000)
        val other = MasterPasswordManager.deriveKey("other".toCharArray(), MasterPasswordManager.generateSalt(), 1_000)
        val cipher = MasterPasswordManager.encryptString("secret", key)

        assertEquals("secret", MasterPasswordManager.decryptString(cipher, key))
        assertFails { MasterPasswordManager.decryptString(cipher, other) }
        assertTrue(MasterPasswordManager.verifyKeyCheck(MasterPasswordManager.createKeyCheck(key), key))
        assertFalse(MasterPasswordManager.verifyKeyCheck(MasterPasswordManager.createKeyCheck(key), other))
    }

    @Test
    fun `legacy vault is verified, migrated, and every field encrypted`(): Unit = runBlocking {
        val vault = TestVault()
        val legacyKey = MasterPasswordManager.deriveLegacyKey(master.toCharArray())
        val userId = vault.createUser()
        transaction(vault.db) {
            val u = User.findById(userId)!!
            Password.new {
                user = u; name = "Mail"; username = "bob"; email = "bob@example.com"; website = "https://mail.example"
                password = MasterPasswordManager.encryptString("hunter2", legacyKey); createdBy = "t"; lastUpdatedBy = "t"
            }
            CreditCard.new {
                user = u; owner = u; name = "Bank"; number = "4111111111111111"; expiryDate = "12/30"; notes = "limit 5k"
                cvc = MasterPasswordManager.encryptString("123", legacyKey); pin = MasterPasswordManager.encryptString("9876", legacyKey)
                createdBy = "t"; lastUpdatedBy = "t"
            }
        }
        vault.signIn(userId)

        assertIs<Result.Error>(vault.auth.setMasterPassword("wrong"))
        assertFalse(vault.appState.isMasterPasswordPresent())
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master))

        val user = vault.users.findById(userId)!!
        assertEquals(EncryptionMigrationService.CURRENT_FORMAT, user.vaultFormat)
        assertNotNull(user.encryptionSalt)

        val (password, card) = transaction(vault.db) { Password.all().first() to CreditCard.all().first().also { it.owner.userName } }
        // Nothing readable is left in the database.
        listOf(password.name, password.username, password.email, password.website, password.password,
            card.name, card.number, card.expiryDate, card.notes, card.cvc, card.pin).forEach { stored ->
            assertNotNull(stored)
            assertFails("'$stored' should be ciphertext") { MasterPasswordManager.decryptString(stored, legacyKey) }
        }

        val passwordView = vault.mapper.toView(password)
        assertEquals("Mail", passwordView.name)
        assertEquals("bob", passwordView.username)
        assertEquals("hunter2", passwordView.password)
        assertTrue(passwordView.readable)

        val cardView = vault.mapper.toView(card)
        assertEquals("4111111111111111", cardView.number)
        assertEquals("12/30", cardView.expiryDate)
        assertEquals("limit 5k", cardView.notes)
        assertEquals("•••• 1111", cardView.maskedNumber)

        vault.appState.clearMasterPassword()
        assertIs<Result.Error>(vault.auth.setMasterPassword("wrong"))
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master))
    }

    @Test
    fun `format 1 vault is upgraded to encrypt names, emails and card notes`(): Unit = runBlocking {
        val vault = TestVault()
        val userId = vault.createUser()
        val salt = MasterPasswordManager.generateSalt()
        val key = MasterPasswordManager.deriveKey(master.toCharArray(), salt, 1_000)
        transaction(vault.db) {
            val u = User.findById(userId)!!
            u.encryptionSalt = salt; u.kdfIterations = 1_000; u.keyCheck = MasterPasswordManager.createKeyCheck(key); u.vaultFormat = 1
            Password.new {
                user = u; name = "Plain name"; email = "plain@example.com"
                password = MasterPasswordManager.encryptString("pw", key); createdBy = "t"; lastUpdatedBy = "t"
            }
        }
        vault.signIn(userId)

        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master))
        assertEquals(2, vault.users.findById(userId)!!.vaultFormat)
        val stored = transaction(vault.db) { Password.all().first() }
        assertNotEquals("Plain name", stored.name)
        assertEquals("Plain name", vault.mapper.toView(stored).name)
        assertEquals("plain@example.com", vault.mapper.toView(stored).email)
    }

    @Test
    fun `empty vault accepts the first master password and verifies later ones`(): Unit = runBlocking {
        val vault = TestVault()
        val userId = vault.createUser()
        vault.signIn(userId)

        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword("First-Pass-9"))
        vault.appState.clearMasterPassword()
        assertIs<Result.Error>(vault.auth.setMasterPassword("Other-Pass-9"))
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword("First-Pass-9"))
    }

    @Test
    fun `entry written with a different key is reported unreadable`(): Unit = runBlocking {
        val vault = TestVault()
        val userId = vault.createUser()
        vault.signIn(userId)
        vault.auth.setMasterPassword(master)

        val foreignKey = MasterPasswordManager.deriveKey("someone else".toCharArray(), MasterPasswordManager.generateSalt(), 1_000)
        val stored = transaction(vault.db) {
            Password.new {
                user = User.findById(userId)!!; name = MasterPasswordManager.encryptString("x", foreignKey)
                password = MasterPasswordManager.encryptString("y", foreignKey); createdBy = "t"; lastUpdatedBy = "t"
            }
        }
        val loaded = (vault.passwords.findById(stored.id.value) as Result.Success).data
        assertFalse(vault.mapper.toView(loaded).readable)
    }

    @Test
    fun `auto-lock wipes the key only after the idle timeout`() {
        val state = AppState()
        state.initializeMasterPassword("pw".toCharArray(), ByteArray(32) { 1 })
        assertFalse(state.lockIfIdle(System.currentTimeMillis() + 1_000))
        assertTrue(state.isMasterPasswordPresent())
        assertTrue(state.lockIfIdle(System.currentTimeMillis() + AppState.AUTO_LOCK_MILLIS + 1_000))
        assertFalse(state.isMasterPasswordPresent())
    }

}
