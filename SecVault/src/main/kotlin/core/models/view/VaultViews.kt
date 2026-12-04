package core.models.view

import java.time.LocalDate
import java.time.LocalDateTime
import java.util.*

/**
 * Decrypted, in-memory views of vault entries. The UI only works with these; database entities stay encrypted.
 *
 * [readable] is false when some field could not be decrypted with the current master password
 * (for example an entry written with a different master password by an old version).
 */
data class PasswordView(
    val id: UUID,
    val name: String,
    val username: String,
    val email: String,
    val password: String,
    val website: String,
    val websiteIcon: String,
    /** Comma-separated [core.models.PasswordCategory] names. */
    val category: String,
    /** TOTP secret or otpauth:// link; empty when none. */
    val totp: String = "",
    /** Custom Auto-Type sequence; empty uses the default. */
    val autoType: String = "",
    val favorite: Boolean,
    val created: LocalDateTime,
    val updated: LocalDateTime,
    val readable: Boolean = true,
    /** Free-text notes. */
    val notes: String = "",
    /** Date the login should be changed by; null when it never expires. */
    val expires: LocalDate? = null,
    /** Extra named values, such as security questions or PINs. */
    val customFields: List<CustomField> = emptyList(),
    /** Group path such as "Work/Servers"; empty for the top level. */
    val group: String = "",
    /** Free-form tags. */
    val tags: List<String> = emptyList(),
    /** Key of the entry icon (see [ui.components.secvault.EntryIcons]); empty uses the first letter. */
    val icon: String = "",
    /** SSH agent settings when one of the attachments is an SSH private key. */
    val sshAgent: SshAgentSettings? = null
) {
    fun isExpired(today: LocalDate = LocalDate.now()): Boolean = expires != null && !expires.isAfter(today)
}

/**
 * A named value on a login. [protected] values are hidden until revealed, like passwords.
 */
data class CustomField(val name: String, val value: String, val protected: Boolean = false)

/**
 * How a login's SSH key is handed to the SSH agent.
 *
 * @property attachment Name of the attachment that holds the OpenSSH private key.
 * @property addOnUnlock Add the key to the agent when the vault is unlocked.
 * @property removeOnLock Remove it again when the vault locks or SecVault closes.
 * @property lifetimeSeconds Ask the agent to drop the key after this many seconds; 0 keeps it.
 * @property confirm Ask the agent to confirm each use of the key.
 */
data class SshAgentSettings(
    val attachment: String = "",
    val addOnUnlock: Boolean = true,
    val removeOnLock: Boolean = true,
    val lifetimeSeconds: Int = 0,
    val confirm: Boolean = false
)

/** A file attached to a login, without its contents. */
data class AttachmentView(
    val id: UUID,
    val name: String,
    val size: Long,
    val created: LocalDateTime,
    val readable: Boolean = true
)

/**
 * An earlier version of a login, saved when it was edited.
 */
data class PasswordHistoryView(
    val id: UUID,
    val changed: LocalDateTime,
    val name: String,
    val username: String,
    val email: String,
    val password: String,
    val website: String,
    val notes: String,
    val totp: String,
    val customFields: List<CustomField>,
    val readable: Boolean = true
)

data class CreditCardView(
    val id: UUID,
    val name: String,
    val ownerId: UUID,
    val ownerName: String,
    val number: String,
    val cvc: String,
    val pin: String,
    val expiryDate: String,
    val notes: String,
    val favorite: Boolean,
    val created: LocalDateTime,
    val updated: LocalDateTime,
    val readable: Boolean = true
) {
    /** True when the MM/YY expiry date is before the current month. */
    val isExpired: Boolean
        get() {
            val match = Regex("""^(\d{2})/(\d{2})$""").find(expiryDate.trim()) ?: return false
            val (month, year) = match.destructured
            val expiry = java.time.YearMonth.of(2000 + year.toInt(), month.toInt().coerceIn(1, 12))
            return expiry.isBefore(java.time.YearMonth.now())
        }

    /** Card number with everything but the last four digits hidden. */
    val maskedNumber: String
        get() = number.filter { it.isDigit() }.takeLast(4).let { if (it.isEmpty()) "•••• ••••" else "•••• $it" }
}

data class NoteView(
    val id: UUID,
    val title: String,
    /** Markdown produced by the rich text editor. */
    val content: String,
    val favorite: Boolean,
    val created: LocalDateTime,
    val updated: LocalDateTime,
    val readable: Boolean = true
) {
    /** First line of plain text, for list previews. */
    val preview: String
        get() = content.lineSequence()
            .map { it.replace(Regex("""[*_#>`~\[\]()]"""), "").trim() }
            .firstOrNull { it.isNotEmpty() }
            ?.take(60)
            ?: ""
}

/**
 * One row in the middle list, for any entry type.
 */
data class VaultListEntry(
    val id: UUID,
    val title: String,
    val description: String,
    val favorite: Boolean,
    val created: LocalDateTime,
    val updated: LocalDateTime,
    val readable: Boolean,
    /** Logins only: group path, tags and icon key. */
    val group: String = "",
    val tags: List<String> = emptyList(),
    val icon: String = ""
)
