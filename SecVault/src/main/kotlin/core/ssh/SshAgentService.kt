package core.ssh

import core.AppState
import core.models.Result
import core.models.view.PasswordView
import core.security.SecurityContext
import core.service.VaultMapper
import org.slf4j.LoggerFactory
import repository.password.PasswordRepository
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * Hands logins' SSH keys to the SSH agent: on unlock for logins set to "add when unlocked", on demand from the
 * details pane, and removes them again when the vault locks (KeePassXC's SSH Agent integration).
 *
 * Keys are stored as attachments; an encrypted key is opened with the login's password.
 */
class SshAgentService(
    private val appState: AppState,
    private val vaultMapper: VaultMapper,
    private val passwordRepository: PasswordRepository,
    private val clientFactory: () -> SshAgentClient = { SshAgentClient() },
) {
    private val logger = LoggerFactory.getLogger(SshAgentService::class.java)

    /** Keys this app added and must remove on lock: base64 public blob → public blob. */
    private val addedForRemoval = ConcurrentHashMap<String, ByteArray>()

    /** Reads the login's key attachment. */
    suspend fun loadKey(view: PasswordView): OpenSshKey {
        val settings = view.sshAgent ?: throw IllegalArgumentException("${view.name} has no SSH key set.")
        val attachments = (passwordRepository.findAttachments(view.id) as? Result.Success)?.data.orEmpty()
        val attachment = attachments.firstOrNull { vaultMapper.toView(it).name == settings.attachment }
            ?: throw IllegalArgumentException("The attachment ${settings.attachment} is missing.")
        val bytes = appState.decryptBytes(attachment.data)
        try {
            val text = bytes.toString(Charsets.UTF_8)
            return try {
                OpenSshKey.parse(text)
            } catch (e: OpenSshKey.PassphraseRequired) {
                OpenSshKey.parse(text, view.password.ifEmpty { null })
            }
        } finally {
            bytes.fill(0)
        }
    }

    /** Adds the login's key to the agent. @return a message for the user. */
    suspend fun add(view: PasswordView): String {
        val settings = view.sshAgent ?: return "${view.name} has no SSH key set."
        val key = try {
            loadKey(view)
        } catch (e: OpenSshKey.PassphraseRequired) {
            return "The key is protected with a passphrase. Store the passphrase as this login's password."
        } catch (e: Exception) {
            return e.message ?: "Couldn't read the SSH key."
        }
        return try {
            clientFactory().addIdentity(key, settings.lifetimeSeconds, settings.confirm)
            if (settings.removeOnLock) addedForRemoval[Base64.getEncoder().encodeToString(key.publicBlob)] = key.publicBlob
            "Added ${key.fingerprint} to the SSH agent"
        } catch (e: Exception) {
            e.message ?: "The SSH agent didn't accept the key."
        } finally {
            key.wipe()
        }
    }

    suspend fun remove(view: PasswordView): String {
        val key = try { loadKey(view) } catch (e: Exception) { return e.message ?: "Couldn't read the SSH key." }
        return try {
            clientFactory().removeIdentity(key.publicBlob)
            addedForRemoval.remove(Base64.getEncoder().encodeToString(key.publicBlob))
            "Removed ${key.fingerprint} from the SSH agent"
        } catch (e: Exception) {
            e.message ?: "The SSH agent didn't remove the key."
        } finally {
            key.wipe()
        }
    }

    /** Adds every key set to "add when unlocked". Called right after the vault unlocks. */
    suspend fun addKeysOnUnlock() {
        val userId = SecurityContext.getUserId ?: return
        val views = (passwordRepository.findAllByUserId(userId) as? Result.Success)?.data.orEmpty()
            .map(vaultMapper::toView)
            .filter { it.readable && it.sshAgent?.addOnUnlock == true }
        if (views.isEmpty()) return
        views.forEach { view -> logger.info("SSH agent: {}", add(view)) }
    }

    /** Removes the keys this app added. Called when the vault locks or the app closes. */
    fun removeKeysOnLock() {
        if (addedForRemoval.isEmpty()) return
        val client = clientFactory()
        addedForRemoval.entries.toList().forEach { (id, blob) ->
            runCatching { client.removeIdentity(blob) }
                .onFailure { logger.warn("SSH agent: couldn't remove a key: {}", it.message) }
            addedForRemoval.remove(id)
        }
    }
}
