package core

import core.models.Result
import core.security.AuthenticationManager.KeyFileChange
import core.security.AuthenticationManager.YubiKeyChange
import core.security.MasterPasswordManager
import core.security.MasterPasswordManager.KdfParams
import core.security.YubiKeyProvider
import kotlinx.coroutines.runBlocking
import testutil.TestVault
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.*

/** A stand-in YubiKey: real HMAC-SHA1 over the challenge with a fixed secret, like a programmed slot. */
private class FakeYubiKey(var secret: ByteArray = ByteArray(20) { it.toByte() }) : YubiKeyProvider {
    var present = true
    var calls = 0
    override fun challengeResponse(slot: Int, challenge: ByteArray): ByteArray {
        calls++
        check(present) { "No YubiKey found. Insert it and try again." }
        return Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(secret, "HmacSHA1")) }.doFinal(challenge)
    }
    override fun unavailableReason(): String? = null
}

class YubiKeyTest {

    private val master = "Correct-Horse-1"
    private val fastArgon = KdfParams(KdfParams.Algorithm.ARGON2ID, iterations = 1, memoryKib = 1024, parallelism = 1)

    @Test
    fun `secret input without a YubiKey is unchanged and the response changes the key`() {
        val file = "key file".toByteArray()
        val response = ByteArray(20) { 7 }
        assertNull(MasterPasswordManager.secretInput(null, null))
        assertContentEquals(MessageDigest.getInstance("SHA-256").digest(file), MasterPasswordManager.secretInput(file, null))
        assertContentEquals(MessageDigest.getInstance("SHA-256").digest(response), MasterPasswordManager.secretInput(null, response))

        val salt = MasterPasswordManager.generateSalt()
        val plain = MasterPasswordManager.deriveKey(master.toCharArray(), file, salt, fastArgon)
        val withKey = MasterPasswordManager.deriveKey(master.toCharArray(), file, salt, fastArgon, response)
        val otherKey = MasterPasswordManager.deriveKey(master.toCharArray(), file, salt, fastArgon, ByteArray(20) { 8 })
        assertFalse(plain.contentEquals(withKey))
        assertFalse(withKey.contentEquals(otherKey))
    }

    @Test
    fun `vault needs the YubiKey once enrolled and opens without it after removal`(): Unit = runBlocking {
        val yubi = FakeYubiKey()
        val vault = TestVault(yubi)
        val userId = vault.createUser()
        vault.signIn(userId)
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master))
        assertNull(vault.auth.yubiKeySlot())
        assertEquals(0, yubi.calls)

        assertIs<Result.Success<String>>(vault.auth.changeCredentials(master, null, null, KeyFileChange.Keep, YubiKeyChange.Use(2)))
        assertEquals(2, vault.auth.yubiKeySlot())

        vault.appState.clearMasterPassword()
        yubi.present = false
        assertIs<Result.Error>(vault.auth.setMasterPassword(master))
        yubi.present = true
        val genuine = yubi.secret
        yubi.secret = ByteArray(20) { 99.toByte() }
        assertIs<Result.Error>(vault.auth.setMasterPassword(master), "a key with another secret must not open the vault")
        yubi.secret = genuine
        assertIs<Result.Error>(vault.auth.setMasterPassword("wrong"))
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master))

        assertIs<Result.Success<String>>(vault.auth.changeCredentials(master, null, null, KeyFileChange.Keep, YubiKeyChange.Remove))
        assertNull(vault.auth.yubiKeySlot())
        vault.appState.clearMasterPassword()
        yubi.present = false
        assertIs<Result.Success<Boolean>>(vault.auth.setMasterPassword(master))
    }
}
