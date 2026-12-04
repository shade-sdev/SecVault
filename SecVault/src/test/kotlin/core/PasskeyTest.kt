package core

import core.models.view.CustomField
import core.security.Passkey
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlin.test.*

class PasskeyTest {

    private fun pem(der: ByteArray) =
        "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(der) + "\n-----END PRIVATE KEY-----\n"

    @Test
    fun `fields round trip and are recognised`() {
        val passkey = Passkey("Y3JlZA", "example.com", "alice", "dXNlcg", "pem")
        val fields = Passkey.toFields(passkey) + CustomField("PIN", "1")
        assertEquals(passkey, Passkey.from(fields))
        assertTrue(Passkey.isPasskeyField(Passkey.PRIVATE_KEY))
        assertFalse(Passkey.isPasskeyField("PIN"))
        assertNull(Passkey.from(listOf(CustomField("PIN", "1"))))
    }

    @Test
    fun `ES256 and Ed25519 assertions verify with the public key`() {
        val clientData = """{"type":"webauthn.get","challenge":"abc","origin":"https://example.com"}""".toByteArray()
        val cases = listOf(
            Triple(KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair(), "SHA256withECDSA", "ES256"),
            Triple(KeyPairGenerator.getInstance("Ed25519").generateKeyPair(), "Ed25519", "EdDSA"),
        )
        for ((pair, algorithm, name) in cases) {
            val passkey = Passkey("Y3JlZA", "example.com", "alice", "dXNlcg", pem(pair.private.encoded))
            assertEquals(name, passkey.algorithmName())
            val assertion = passkey.sign(clientData)

            val data = assertion.authenticatorData
            assertEquals(37, data.size)
            assertContentEquals(MessageDigest.getInstance("SHA-256").digest("example.com".toByteArray()), data.copyOf(32))
            assertEquals(0x1D, data[32].toInt() and 0xFF)

            val ok = Signature.getInstance(algorithm).run {
                initVerify(pair.public)
                update(data)
                update(MessageDigest.getInstance("SHA-256").digest(clientData))
                verify(assertion.signature)
            }
            assertTrue(ok, name)
        }
    }
}
