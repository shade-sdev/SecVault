package core.models.view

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
    val readable: Boolean
)
