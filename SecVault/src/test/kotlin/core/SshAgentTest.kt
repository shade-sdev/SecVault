package core

import core.ssh.BcryptPbkdf
import core.ssh.OpenSshKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SshAgentTest {

    /** Throwaway keys made by the real ssh-keygen, so no private key is stored in the repository. */
    private class Generated(val text: String, val fingerprint: String, val comment: String)

    private val sshKeygen: String? by lazy {
        val candidates = listOf("ssh-keygen", """C:\Windows\System32\OpenSSH\ssh-keygen.exe""")
        candidates.firstOrNull { runCatching { ProcessBuilder(it, "-?").redirectErrorStream(true).start().waitFor() }.isSuccess }
    }

    private fun generate(type: String, passphrase: String): Generated? {
        val tool = sshKeygen ?: return null
        val dir = java.nio.file.Files.createTempDirectory("secvault-ssh-test").toFile()
        try {
            val file = java.io.File(dir, "key")
            val comment = "secvault-test-$type"
            val made = ProcessBuilder(tool, "-q", "-t", type, "-N", passphrase, "-C", comment, "-f", file.absolutePath)
                .redirectErrorStream(true).start().apply { outputStream.close() }.waitFor()
            check(made == 0) { "ssh-keygen failed for $type" }
            val listing = ProcessBuilder(tool, "-l", "-E", "sha256", "-f", file.absolutePath + ".pub")
                .redirectErrorStream(true).start().let { p -> p.inputStream.readBytes().toString(Charsets.UTF_8).also { p.waitFor() } }
            val fingerprint = listing.split(" ").first { it.startsWith("SHA256:") }
            return Generated(file.readText(), fingerprint, comment)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `blowfish constants are the digits of pi`() {
        val words = core.ssh.Blowfish.piWords(18 + 1024)
        assertEquals(0x243F6A88, words[0])
        assertEquals(0x85A308D3.toInt(), words[1])
        assertEquals(0x8979FB1B.toInt(), words[17])
        assertEquals(0xD1310BA6.toInt(), words[18])          // S0[0]
        assertEquals(0x3AC372E6, words[18 + 1023])            // S3[255]
    }

    @Test
    fun `bcrypt_pbkdf matches the reference vector`() {
        // From the Go x/crypto ssh/bcrypt_pbkdf tests.
        val key = BcryptPbkdf.derive("password".toByteArray(), "salt".toByteArray(), 32, 4)
        val expected = intArrayOf(
            0x5b, 0xbf, 0x0c, 0xc2, 0x93, 0x58, 0x7f, 0x1c, 0x36, 0x35, 0x55, 0x5c, 0x27, 0x79, 0x65, 0x98,
            0xd4, 0x7e, 0x57, 0x90, 0x71, 0xbf, 0x42, 0x7e, 0x9d, 0x8f, 0xbe, 0x84, 0x2a, 0xba, 0x34, 0xd9
        ).map { it.toByte() }.toByteArray()
        assertTrue(expected.contentEquals(key), key.joinToString(",") { "%02x".format(it) })
    }

    @Test
    fun `parses and decrypts keys made by ssh-keygen`() {
        val types = mapOf("ed25519" to "ssh-ed25519", "rsa" to "ssh-rsa", "ecdsa" to "ecdsa-sha2-nistp256")
        for ((type, wireType) in types) {
            val plain = generate(type, "") ?: return println("ssh-keygen not found; skipping")
            val key = OpenSshKey.parse(plain.text)
            assertEquals(wireType, key.type)
            assertEquals(plain.fingerprint, key.fingerprint, type)
            assertEquals(plain.comment, key.comment)

            val encrypted = generate(type, "test passphrase")!!
            assertFailsWith<OpenSshKey.PassphraseRequired>(type) { OpenSshKey.parse(encrypted.text) }
            assertFailsWith<OpenSshKey.PassphraseRequired>(type) { OpenSshKey.parse(encrypted.text, "wrong") }
            assertEquals(encrypted.fingerprint, OpenSshKey.parse(encrypted.text, "test passphrase").fingerprint, type)
        }
    }

    @Test
    fun `agent payload is the private section`() {
        val plain = generate("ed25519", "") ?: return
        val key = OpenSshKey.parse(plain.text)
        // string "ssh-ed25519" + string pub(32) + string priv(64) + string comment
        assertEquals(4 + 11 + 4 + 32 + 4 + 64 + 4 + plain.comment.length, key.agentKey.size)
    }

    @Test
    fun `explains PEM keys`() {
        val e = assertFailsWith<IllegalArgumentException> { OpenSshKey.parse("-----BEGIN RSA PRIVATE KEY-----\nabc\n-----END RSA PRIVATE KEY-----") }
        assertTrue(e.message!!.contains("ssh-keygen -p"))
    }
}
