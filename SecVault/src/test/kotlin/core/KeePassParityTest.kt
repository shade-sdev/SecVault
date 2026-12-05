package core

import core.autotype.AutoTypeSequence
import core.models.Result
import core.models.dto.PasswordDto
import core.models.view.CustomField
import core.security.AuthenticationManager.KeyFileChange
import core.security.MasterPasswordManager
import core.security.MasterPasswordManager.KdfParams
import core.security.PasswordHealth
import core.service.CsvInterop
import core.service.CustomFields
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import repository.password.Password
import repository.password.PasswordRepository
import repository.user.User
import testutil.TestVault
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.*
import kotlin.test.*

/**
 * Argon2id, key files, entry history, notes/expiry/custom fields, CSV interop and locking.
 */
class KeePassParityTest {

    private val master = "Correct-Horse-1"

    // Small Argon2 settings keep the tests fast; the app uses KdfParams.DEFAULT.
    private val fastArgon = KdfParams(KdfParams.Algorithm.ARGON2ID, iterations = 1, memoryKib = 1024, parallelism = 1)

    @Test
    fun `argon2id is deterministic and the key file changes the key`() {
        val salt = MasterPasswordManager.generateSalt()
        val a = MasterPasswordManager.deriveKey(master.toCharArray(), null, salt, fastArgon)
        val b = MasterPasswordManager.deriveKey(master.toCharArray(), null, salt, fastArgon)
        val withFile = MasterPasswordManager.deriveKey(master.toCharArray(), "key file".toByteArray(), salt, fastArgon)
        val otherFile = MasterPasswordManager.deriveKey(master.toCharArray(), "other file".toByteArray(), salt, fastArgon)

        assertEquals(32, a.size)
        assertContentEquals(a, b)
        assertFalse(a.contentEquals(withFile))
        assertFalse(withFile.contentEquals(otherFile))
        assertFails { MasterPasswordManager.deriveKey(master.toCharArray(), "x".toByteArray(), salt, KdfParams(KdfParams.Algorithm.PBKDF2, 1000)) }
    }

    @Test
    fun `PBKDF2 vault moves to Argon2id on unlock and stays readable`(): Unit = runBlocking {
        val vault = TestVault()
        val userId = vault.createUser()
        val salt = MasterPasswordManager.generateSalt()
        val key = MasterPasswordManager.deriveKey(master.toCharArray(), salt, 1_000)
        transaction(vault.db) {
            val u = User.findById(userId)!!
            u.encryptionSalt = salt; u.kdfIterations = 1_000; u.keyCheck = MasterPasswordManager.createKeyCheck(key); u.vaultFormat = 2
            Password.new {
                user = u; name = MasterPasswordManager.encryptString("Mail", key)
                password = MasterPasswordManager.encryptString("hunter2", key); createdBy = "t"; lastUpdatedBy = "t"
            }
        }
        vault.signIn(userId)

        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master))
        val user = vault.users.findById(userId)!!
        assertEquals("argon2id", user.kdf)
        assertEquals(KdfParams.DEFAULT.memoryKib, user.kdfMemoryKib)
        assertNotEquals(salt, user.encryptionSalt)

        val view = vault.mapper.toView(transaction(vault.db) { Password.all().first() })
        assertEquals("hunter2", view.password)

        vault.appState.clearMasterPassword()
        assertIs<Result.Error>(vault.auth.setMasterPassword("wrong"))
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master))
    }

    @Test
    fun `key file is required once set and can be removed`(): Unit = runBlocking {
        val vault = unlockedVault()
        val keyFile = MasterPasswordManager.generateKeyFile()
        addLogin(vault, "Bank", "pw-1")

        assertIs<Result.Success<String>>(vault.auth.changeCredentials(master, null, null, KeyFileChange.Use(keyFile)))
        assertTrue(vault.auth.keyFileRequired())

        vault.appState.clearMasterPassword()
        assertIs<Result.Error>(vault.auth.setMasterPassword(master))
        assertIs<Result.Error>(vault.auth.setMasterPassword(master, "wrong file".toByteArray()))
        assertIs<Result.Error>(vault.auth.setMasterPassword("wrong", keyFile))
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master, keyFile))
        assertEquals("pw-1", loginViews(vault).single().password)

        // Removing needs the current key file too.
        assertIs<Result.Error>(vault.auth.changeCredentials(master, null, null, KeyFileChange.Remove))
        assertIs<Result.Success<String>>(vault.auth.changeCredentials(master, keyFile, null, KeyFileChange.Remove))
        vault.appState.clearMasterPassword()
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master))
        assertEquals("pw-1", loginViews(vault).single().password)
    }

    @Test
    fun `edits keep history, restoring works, and re-keying covers history and new fields`(): Unit = runBlocking {
        val vault = unlockedVault()
        val id = addLogin(vault, "Mail", "first", notes = "recovery: 1234", expires = "2030-01-31",
            fields = listOf(CustomField("PIN", "4321", protected = true)))

        repeat(PasswordRepository.HISTORY_LIMIT + 2) { i -> updateLogin(vault, id, "Mail", "pw-$i") }
        val history = (vault.passwords.findHistory(id) as Result.Success).data.map(vault.mapper::toView)
        assertEquals(PasswordRepository.HISTORY_LIMIT, history.size)
        assertEquals("pw-${PasswordRepository.HISTORY_LIMIT}", history.first().password, "newest first")

        val oldest = history.last()
        assertIs<Result.Success<Boolean>>(vault.passwords.restoreVersion(id, oldest.id, "t"))
        assertEquals(oldest.password, loginViews(vault).single().password)

        assertIs<Result.Success<String>>(vault.auth.changeMasterPassword(master, "New-Master-2"))
        vault.appState.clearMasterPassword()
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword("New-Master-2"))
        val reloaded = (vault.passwords.findHistory(id) as Result.Success).data.map(vault.mapper::toView)
        assertTrue(reloaded.all { it.readable })
        assertEquals(PasswordRepository.HISTORY_LIMIT, reloaded.size)

        assertIs<Result.Success<Boolean>>(vault.passwords.purge(id))
        assertTrue((vault.passwords.findHistory(id) as Result.Success).data.isEmpty())
    }

    @Test
    fun `notes, expiry and custom fields round trip`(): Unit = runBlocking {
        val vault = unlockedVault()
        addLogin(vault, "Bank", "pw", notes = "line 1\nline 2", expires = "2020-05-01",
            fields = listOf(CustomField("Security answer", "Rex", protected = true), CustomField("Account", "42")))

        val view = loginViews(vault).single()
        assertEquals("line 1\nline 2", view.notes)
        assertEquals(LocalDate.of(2020, 5, 1), view.expires)
        assertTrue(view.isExpired())
        assertEquals(listOf(CustomField("Security answer", "Rex", true), CustomField("Account", "42")), view.customFields)

        val report = PasswordHealth.analyze(listOf(view), LocalDateTime.now())
        assertEquals(1, report.count(PasswordHealth.Kind.EXPIRED))

        val steps = AutoTypeSequence.parse("{S:security answer}{TAB}{NOTES}").getOrThrow()
        assertEquals(AutoTypeSequence.Step.Custom("security answer"), steps.first())
        assertEquals("Rex", AutoTypeSequence.customValue("security answer", view))
        assertEquals("", AutoTypeSequence.customValue("missing", view))
        assertTrue(AutoTypeSequence.parse("{S:}").isFailure)
    }

    @Test
    fun `CSV export reads back, and KeePassXC and Bitwarden files import`() {
        val view = core.models.view.PasswordView(
            UUID.randomUUID(), "Mail \"work\"", "bob", "bob@example.com", "p,a\"ss\nword", "https://mail.example", "",
            "SOCIAL", "otpauth://totp/x?secret=JBSWY3DPEHPK3PXP", "", false, LocalDateTime.now(), LocalDateTime.now(),
            notes = "note", customFields = listOf(CustomField("PIN", "1"))
        )
        val csv = CsvInterop.toKeePassXcCsv(listOf(view))
        val back = CsvInterop.parseLogins(csv).single()
        assertEquals("Mail \"work\"", back.title)
        assertEquals("p,a\"ss\nword", back.password)
        assertEquals("https://mail.example", back.url)
        assertEquals("otpauth://totp/x?secret=JBSWY3DPEHPK3PXP", back.totp)
        assertTrue("Email: bob@example.com" in back.notes && "PIN: 1" in back.notes)
        assertEquals("Social", back.group)

        val keepass = "﻿\"Group\",\"Title\",\"Username\",\"Password\",\"URL\",\"Notes\",\"TOTP\",\"Icon\",\"Last Modified\",\"Created\"\r\n" +
                "\"Root\",\"GitHub\",\"me\",\"s3cret\",\"https://github.com\",\"\",\"\",\"0\",\"\",\"\"\r\n" +
                "\"Root\",\"No password\",\"me\",\"\",\"\",\"\",\"\",\"0\",\"\",\"\"\r\n"
        val logins = CsvInterop.parseLogins(keepass)
        assertEquals(1, logins.size)
        assertEquals(emptyList(), logins.single().customFields)

        val bitwarden = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n" +
                "Work,,login,,,,0,https://www.example.com/login,ann@example.com,pw1,\n" +
                ",,note,Secure note,text,,0,,,,\n"
        val bw = CsvInterop.parseLogins(bitwarden).single()
        assertEquals("example.com", bw.title, "falls back to the site's host")
        assertEquals("ann@example.com", bw.username)
        assertEquals("Work", bw.group)

        assertFails { CsvInterop.parseLogins("name,url\nx,y\n") }
    }

    @Test
    fun `CSV import encrypts logins and skips duplicates`(): Unit = runBlocking {
        val vault = unlockedVault()
        val service = core.service.CsvService(vault.appState, vault.mapper, vault.db)
        val csv = "name,url,username,password\nGitHub,https://github.com,me@example.com,pw1\nGitHub,https://github.com,me@example.com,pw1\n"

        assertEquals("Imported 1 login, skipped 1 already in your vault.", (service.importCsv(csv) as Result.Success).data)
        val view = loginViews(vault).single()
        assertEquals("me@example.com", view.email)
        assertEquals("pw1", view.password)
        val stored = transaction(vault.db) { Password.all().first() }
        assertNotEquals("pw1", stored.password)
        assertTrue((service.exportCsv() as Result.Success).data.contains("\"GitHub\""))
    }

    @Test
    fun `vault locks on Windows lock, after sleep, and on idle unless set to never`() {
        val state = AppState()
        var now = System.currentTimeMillis()
        var locked = false
        val watcher = SessionLockWatcher(state, sessionLocked = { locked }, clock = { now }, sleepGapMillis = 60_000)
        fun unlock() = state.initializeMasterPassword("pw".toCharArray(), ByteArray(32) { 1 })

        unlock()
        now += 3_000
        assertNull(watcher.tick())
        locked = true
        now += 3_000
        assertEquals("Windows was locked", watcher.tick())
        assertFalse(state.isMasterPasswordPresent())

        locked = false
        unlock()
        now += 5 * 60_000 // the PC slept
        assertEquals("the PC was asleep", watcher.tick())

        state.applyLockSettings(autoLockMinutes = 0, lockOnSessionLock = false)
        unlock()
        locked = true
        now += 2 * 60 * 60_000
        assertNull(watcher.tick(), "never locks when both are off")
        assertTrue(state.isMasterPasswordPresent())

        state.applyLockSettings(autoLockMinutes = 1, lockOnSessionLock = false)
        now += 3_000
        assertEquals("it was idle", watcher.tick())
    }

    @Test
    fun `custom fields drop blank names and survive bad json`() {
        assertNull(CustomFields.toJson(listOf(CustomField("  ", "x"))))
        assertEquals(emptyList(), CustomFields.fromJson("not json"))
        val json = CustomFields.toJson(listOf(CustomField(" PIN ", "1", true)))
        assertEquals(listOf(CustomField("PIN", "1", true)), CustomFields.fromJson(json))
    }

    private suspend fun unlockedVault(): TestVault {
        val vault = TestVault()
        val userId = vault.createUser()
        vault.signIn(userId)
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master))
        return vault
    }

    private suspend fun addLogin(
        vault: TestVault, name: String, password: String,
        notes: String? = null, expires: String? = null, fields: List<CustomField> = emptyList()
    ): UUID {
        val user = core.security.SecurityContext.authenticatedUser!!
        vault.passwords.save(dto(vault, user, name, password, notes, expires, fields))
        return transaction(vault.db) { Password.all().toList().last().id.value }
    }

    private suspend fun updateLogin(vault: TestVault, id: UUID, name: String, password: String) {
        val user = core.security.SecurityContext.authenticatedUser!!
        vault.passwords.update(id, "t", dto(vault, user, name, password, null, null, emptyList()))
    }

    private fun dto(vault: TestVault, user: User, name: String, password: String, notes: String?, expires: String?, fields: List<CustomField>) =
        PasswordDto(
            userName = vault.mapper.encryptOptional("bob"), email = null, password = vault.mapper.encrypt(password),
            name = vault.mapper.encrypt(name), website = null, icon = null, passwordCategory = null, user = user,
            notes = vault.mapper.encryptOptional(notes), expires = vault.mapper.encryptOptional(expires),
            customFields = vault.mapper.encryptOptional(CustomFields.toJson(fields))
        )

    private suspend fun loginViews(vault: TestVault) =
        (vault.passwords.findAllByUserId(core.security.SecurityContext.getUserId!!) as Result.Success).data.map(vault.mapper::toView)
}
