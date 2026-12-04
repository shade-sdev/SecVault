package core.security

import java.io.File
import java.security.SecureRandom
import java.util.HexFormat
import java.util.concurrent.TimeUnit

/**
 * YubiKey HMAC-SHA1 challenge-response (the "Challenge-Response" OTP slot mode KeePassXC also uses).
 *
 * The vault stores a random challenge; unlocking sends it to the key, and the 20-byte response is mixed into the
 * key derivation together with the master password (and key file). Without the YubiKey, or another key programmed
 * with the same secret, the vault can't be opened.
 */
interface YubiKeyProvider {
    /** Sends [challenge] to [slot] (1 or 2) and returns the HMAC-SHA1 response. May wait for a touch. */
    fun challengeResponse(slot: Int, challenge: ByteArray): ByteArray

    /** A short description of what's missing when the provider can't be used, or null when it's ready. */
    fun unavailableReason(): String?
}

object YubiKeyChallenge {
    private val random = SecureRandom()

    /** A new random 32-byte challenge, hex-encoded for storage. */
    fun newChallenge(): String = HexFormat.of().formatHex(ByteArray(32).also { random.nextBytes(it) })

    fun decode(hex: String): ByteArray = HexFormat.of().parseHex(hex)
}

/**
 * Uses Yubico's YubiKey Manager command line (`ykman otp calculate`). Install YubiKey Manager from
 * yubico.com, and program a slot with: `ykman otp chalresp --generate --touch 2`.
 */
class YkmanYubiKey(private val timeoutSeconds: Long = 30) : YubiKeyProvider {

    private val executable: String? by lazy { findYkman() }

    override fun unavailableReason(): String? =
        if (executable == null) "YubiKey Manager (ykman) isn't installed. Get it from yubico.com, then try again." else null

    override fun challengeResponse(slot: Int, challenge: ByteArray): ByteArray {
        require(slot == 1 || slot == 2) { "The YubiKey slot must be 1 or 2." }
        val ykman = executable ?: throw IllegalStateException(unavailableReason())
        val process = ProcessBuilder(ykman, "otp", "calculate", slot.toString(), HexFormat.of().formatHex(challenge))
            .redirectErrorStream(true)
            .start()
        process.outputStream.close()
        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            throw IllegalStateException("The YubiKey didn't answer. Insert it and touch it when it blinks.")
        }
        val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
        val hex = Regex("""\b[0-9a-fA-F]{40}\b""").find(output)?.value
        if (process.exitValue() != 0 || hex == null) {
            val detail = output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }.orEmpty()
            throw IllegalStateException(
                when {
                    "no yubikey" in output.lowercase() -> "No YubiKey found. Insert it and try again."
                    "not configured" in output.lowercase() || "empty" in output.lowercase() ->
                        "Slot $slot of the YubiKey isn't set up for challenge-response. Run: ykman otp chalresp --generate --touch $slot"
                    else -> "The YubiKey challenge failed: $detail"
                }
            )
        }
        return HexFormat.of().parseHex(hex)
    }

    private fun findYkman(): String? {
        val windows = System.getProperty("os.name").orEmpty().startsWith("Windows")
        val name = if (windows) "ykman.exe" else "ykman"
        val fromPath = System.getenv("PATH").orEmpty().split(File.pathSeparator)
            .map { File(it, name) }.firstOrNull { it.isFile }
        val known = listOf(
            File(System.getenv("ProgramFiles") ?: "C:\\Program Files", "Yubico\\YubiKey Manager\\ykman.exe"),
            File(System.getenv("ProgramFiles") ?: "C:\\Program Files", "Yubico\\YubiKey Manager CLI\\ykman.exe"),
            File("/opt/homebrew/bin/ykman"),
            File("/usr/local/bin/ykman"),
            File("/usr/bin/ykman"),
        )
        return (listOfNotNull(fromPath) + known).firstOrNull { it.isFile }?.absolutePath
    }
}
