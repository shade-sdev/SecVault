package core.security

import core.bestEffort
import core.models.view.CustomField
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.util.*

/**
 * A passkey (WebAuthn credential) stored on a login, in the same attributes KeePassXC uses, so passkeys move
 * between SecVault and KeePassXC through KDBX import/export unchanged.
 *
 * Signing in to a website with a stored passkey needs a browser extension that hands the WebAuthn request to
 * SecVault; [sign] builds the assertion such an extension returns to the site.
 */
data class Passkey(
    val credentialId: String,
    val relyingParty: String,
    val username: String,
    val userHandle: String,
    val privateKeyPem: String,
) {

    /** The parts of a WebAuthn assertion response (authenticatorData, signature, credential id, user handle). */
    class Assertion(val authenticatorData: ByteArray, val signature: ByteArray, val credentialId: String, val userHandle: String)

    /**
     * Signs a WebAuthn `navigator.credentials.get()` request. [clientDataJson] is the client data the browser
     * built for the request. The signature counter is 0, as KeePassXC and most synced passkeys use.
     */
    fun sign(clientDataJson: ByteArray, userVerified: Boolean = true): Assertion {
        val sha256 = MessageDigest.getInstance("SHA-256")
        val rpIdHash = sha256.digest(relyingParty.toByteArray(Charsets.UTF_8))
        // Flags: user present (0x01), user verified (0x04), backup eligible and backed up (0x08, 0x10) like KeePassXC.
        val flags = (0x01 or (if (userVerified) 0x04 else 0) or 0x08 or 0x10).toByte()
        val authenticatorData = ByteBuffer.allocate(37).put(rpIdHash).put(flags).putInt(0).array()
        val clientDataHash = MessageDigest.getInstance("SHA-256").digest(clientDataJson)

        val key = privateKey()
        val algorithm = when (key.algorithm) {
            "EC" -> "SHA256withECDSA"
            "RSA" -> "SHA256withRSA"
            "Ed25519", "EdDSA" -> "Ed25519"
            else -> throw IllegalArgumentException("Unsupported passkey key type: ${key.algorithm}")
        }
        val signature = Signature.getInstance(algorithm).run {
            initSign(key)
            update(authenticatorData)
            update(clientDataHash)
            sign()
        }
        return Assertion(authenticatorData, signature, credentialId, userHandle)
    }

    /** The key type, for display: ES256, RS256 or EdDSA. */
    fun algorithmName(): String = runCatching {
        when (privateKey().algorithm) { "EC" -> "ES256"; "RSA" -> "RS256"; else -> "EdDSA" }
    }.getOrDefault("Unknown")

    private fun privateKey(): PrivateKey {
        val der = Base64.getMimeDecoder().decode(
            privateKeyPem.lineSequence().filterNot { it.startsWith("-----") }.joinToString("").trim()
        )
        val spec = PKCS8EncodedKeySpec(der)
        for (type in listOf("EC", "Ed25519", "RSA")) {
            bestEffort { return KeyFactory.getInstance(type).generatePrivate(spec) }
        }
        throw IllegalArgumentException("The passkey's private key couldn't be read.")
    }

    companion object {
        const val CREDENTIAL_ID = "KPEX_PASSKEY_CREDENTIAL_ID"
        const val PRIVATE_KEY = "KPEX_PASSKEY_PRIVATE_KEY_PEM"
        const val RELYING_PARTY = "KPEX_PASSKEY_RELYING_PARTY"
        const val USERNAME = "KPEX_PASSKEY_USERNAME"
        const val USER_HANDLE = "KPEX_PASSKEY_USER_HANDLE"

        private val FIELDS = setOf(CREDENTIAL_ID, PRIVATE_KEY, RELYING_PARTY, USERNAME, USER_HANDLE)

        /** True for the attributes that make up a passkey, which the details pane shows as one panel. */
        fun isPasskeyField(name: String): Boolean = name in FIELDS

        /** The login's passkey, if its custom fields hold one. */
        fun from(fields: List<CustomField>): Passkey? {
            val byName = fields.associate { it.name to it.value }
            val credentialId = byName[CREDENTIAL_ID]?.takeIf { it.isNotBlank() } ?: return null
            val key = byName[PRIVATE_KEY]?.takeIf { it.isNotBlank() } ?: return null
            return Passkey(
                credentialId = credentialId,
                relyingParty = byName[RELYING_PARTY].orEmpty(),
                username = byName[USERNAME].orEmpty(),
                userHandle = byName[USER_HANDLE].orEmpty(),
                privateKeyPem = key,
            )
        }

        /** The custom fields that store [passkey]; the private key and user handle are protected. */
        fun toFields(passkey: Passkey): List<CustomField> = listOf(
            CustomField(CREDENTIAL_ID, passkey.credentialId, protected = true),
            CustomField(PRIVATE_KEY, passkey.privateKeyPem, protected = true),
            CustomField(RELYING_PARTY, passkey.relyingParty),
            CustomField(USERNAME, passkey.username),
            CustomField(USER_HANDLE, passkey.userHandle, protected = true),
        )
    }
}
