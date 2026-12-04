package core.ssh

import java.io.DataInputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.SocketChannel

/**
 * Talks to the running SSH agent (draft-miller-ssh-agent): the Windows OpenSSH agent's named pipe, or the
 * Unix socket in SSH_AUTH_SOCK on macOS and Linux.
 */
class SshAgentClient(private val endpoint: String? = defaultEndpoint()) {

    companion object {
        private const val SSH_AGENT_FAILURE = 5
        private const val SSH_AGENT_SUCCESS = 6
        private const val SSH2_AGENTC_REQUEST_IDENTITIES = 11
        private const val SSH2_AGENT_IDENTITIES_ANSWER = 12
        private const val SSH2_AGENTC_ADD_IDENTITY = 17
        private const val SSH2_AGENTC_REMOVE_IDENTITY = 18
        private const val SSH2_AGENTC_ADD_ID_CONSTRAINED = 25
        private const val SSH_AGENT_CONSTRAIN_LIFETIME = 1
        private const val SSH_AGENT_CONSTRAIN_CONFIRM = 2

        const val WINDOWS_PIPE = """\\.\pipe\openssh-ssh-agent"""

        private val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")

        fun defaultEndpoint(): String? {
            val sock = System.getenv("SSH_AUTH_SOCK")?.takeIf { it.isNotBlank() }
            return when {
                isWindows && sock != null && sock.startsWith("""\\.\pipe\""") -> sock
                isWindows -> WINDOWS_PIPE
                else -> sock
            }
        }
    }

    /** True if an agent answers. */
    fun isAvailable(): Boolean = runCatching { listIdentities() }.isSuccess

    /** Public key blobs of the keys the agent holds. */
    fun listIdentities(): List<ByteArray> {
        val reply = request(SshWriter().byte(SSH2_AGENTC_REQUEST_IDENTITIES).bytes())
        require(reply.isNotEmpty() && reply[0].toInt() == SSH2_AGENT_IDENTITIES_ANSWER) { "Unexpected answer from the SSH agent." }
        val reader = SshReader(ByteBuffer.wrap(reply, 1, reply.size - 1))
        return List(reader.uint32()) { reader.string().also { reader.string() } }
    }

    fun addIdentity(key: OpenSshKey, lifetimeSeconds: Int = 0, confirm: Boolean = false) {
        val constrained = lifetimeSeconds > 0 || confirm
        val writer = SshWriter().byte(if (constrained) SSH2_AGENTC_ADD_ID_CONSTRAINED else SSH2_AGENTC_ADD_IDENTITY).raw(key.agentKey)
        if (lifetimeSeconds > 0) writer.byte(SSH_AGENT_CONSTRAIN_LIFETIME).uint32(lifetimeSeconds)
        if (confirm) writer.byte(SSH_AGENT_CONSTRAIN_CONFIRM)
        val message = writer.bytes()
        try {
            expectSuccess(request(message), "The SSH agent refused the key ${key.comment.ifBlank { key.type }}.")
        } finally {
            message.fill(0)
        }
    }

    fun removeIdentity(publicBlob: ByteArray) {
        expectSuccess(request(SshWriter().byte(SSH2_AGENTC_REMOVE_IDENTITY).string(publicBlob).bytes()), "The SSH agent didn't remove the key.")
    }

    private fun expectSuccess(reply: ByteArray, error: String) {
        when (reply.firstOrNull()?.toInt()) {
            SSH_AGENT_SUCCESS -> {}
            SSH_AGENT_FAILURE -> throw IOException(error)
            else -> throw IOException("Unexpected answer from the SSH agent.")
        }
    }

    /** Sends one framed message and returns the reply payload. */
    private fun request(payload: ByteArray): ByteArray {
        val target = endpoint ?: throw IOException(
            if (isWindows) "No SSH agent found." else "SSH_AUTH_SOCK isn't set, so no SSH agent was found."
        )
        val frame = SshWriter().string(payload).bytes()
        try {
            return if (isWindows) {
                val opened = try {
                    RandomAccessFile(target, "rw")
                } catch (e: java.io.FileNotFoundException) {
                    throw IOException(
                        "No SSH agent is running. Start the OpenSSH Authentication Agent service " +
                                "(Services, or in an admin PowerShell: Set-Service ssh-agent -StartupType Automatic; Start-Service ssh-agent)."
                    )
                }
                opened.use { pipe ->
                    pipe.write(frame)
                    val length = pipe.readInt()
                    require(length in 1..(256 * 1024)) { "Unexpected answer from the SSH agent." }
                    ByteArray(length).also { pipe.readFully(it) }
                }
            } else {
                SocketChannel.open(StandardProtocolFamily.UNIX).use { channel ->
                    channel.connect(UnixDomainSocketAddress.of(target))
                    Channels.newOutputStream(channel).apply { write(frame); flush() }
                    val input = DataInputStream(Channels.newInputStream(channel))
                    val length = input.readInt()
                    require(length in 1..(256 * 1024)) { "Unexpected answer from the SSH agent." }
                    ByteArray(length).also { input.readFully(it) }
                }
            }
        } finally {
            frame.fill(0)
        }
    }
}
