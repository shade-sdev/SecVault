package core.service

import core.AppState
import core.models.view.*
import repository.creditcard.CreditCard
import repository.note.Note
import repository.password.Password
import repository.password.PasswordHistory

/**
 * Decrypts database entities into [core.models.view] objects and encrypts values for storage.
 * Must only be used while the vault is unlocked.
 */
class VaultMapper(private val appState: AppState) {

    private inner class Decryptor {
        var readable = true

        fun text(value: String?): String {
            if (value.isNullOrEmpty()) return ""
            return try {
                appState.decryptPassword(value)
            } catch (e: Exception) {
                readable = false
                ""
            }
        }
    }

    fun toView(password: Password): PasswordView {
        val d = Decryptor()
        return PasswordView(
            id = password.id.value,
            name = d.text(password.name),
            username = d.text(password.username),
            email = d.text(password.email),
            password = d.text(password.password),
            website = d.text(password.website),
            websiteIcon = d.text(password.websiteIcon),
            category = d.text(password.passwordCategory),
            totp = d.text(password.totp),
            autoType = d.text(password.autoType),
            favorite = password.favorite,
            created = password.creationDateTime,
            updated = password.lastUpdateDateTime,
            notes = d.text(password.notes),
            expires = d.text(password.expires).let { parseDate(it) },
            customFields = CustomFields.fromJson(d.text(password.customFields)),
            group = Groups.normalize(d.text(password.groupPath)),
            tags = Tags.parse(d.text(password.tags)),
            icon = d.text(password.icon),
            sshAgent = CustomFields.sshFromJson(d.text(password.sshAgent)),
        ).let { it.copy(readable = d.readable) }
    }

    fun toView(attachment: repository.password.PasswordAttachment): AttachmentView {
        val d = Decryptor()
        return AttachmentView(
            id = attachment.id.value,
            name = d.text(attachment.name),
            size = attachment.size,
            created = attachment.created,
        ).let { it.copy(readable = d.readable) }
    }

    fun toView(history: PasswordHistory): PasswordHistoryView {
        val d = Decryptor()
        return PasswordHistoryView(
            id = history.id.value,
            changed = history.changed,
            name = d.text(history.name),
            username = d.text(history.username),
            email = d.text(history.email),
            password = d.text(history.secret),
            website = d.text(history.website),
            notes = d.text(history.notes),
            totp = d.text(history.totp),
            customFields = CustomFields.fromJson(d.text(history.customFields)),
        ).let { it.copy(readable = d.readable) }
    }

    private fun parseDate(value: String): java.time.LocalDate? =
        value.takeIf { it.isNotBlank() }?.let { runCatching { java.time.LocalDate.parse(it.trim()) }.getOrNull() }

    fun toView(card: CreditCard): CreditCardView {
        val d = Decryptor()
        return CreditCardView(
            id = card.id.value,
            name = d.text(card.name),
            ownerId = card.owner.id.value,
            ownerName = card.owner.userName,
            number = d.text(card.number),
            cvc = d.text(card.cvc),
            pin = d.text(card.pin),
            expiryDate = d.text(card.expiryDate),
            notes = d.text(card.notes),
            favorite = card.favorite,
            created = card.creationDateTime,
            updated = card.lastUpdateDateTime,
        ).let { it.copy(readable = d.readable) }
    }

    fun toView(note: Note): NoteView {
        val d = Decryptor()
        return NoteView(
            id = note.id.value,
            title = d.text(note.title),
            content = d.text(note.content),
            favorite = note.favorite,
            created = note.creationDateTime,
            updated = note.lastUpdateDateTime,
        ).let { it.copy(readable = d.readable) }
    }

    /** Encrypts a required value. */
    fun encrypt(value: String): String = appState.encryptString(value)

    /** Encrypts an optional value; blank values are stored as null. */
    fun encryptOptional(value: String?): String? = value?.takeIf { it.isNotBlank() }?.let { appState.encryptString(it) }

}
