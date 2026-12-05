package core.service

import core.models.view.CreditCardView
import core.models.view.NoteView
import core.models.view.PasswordView
import core.security.Passkey
import java.time.LocalDateTime
import java.util.UUID

/**
 * Starting points for "Clone": a new entry that keeps what several accounts on the same site share and leaves
 * out what belongs to one account. The clone opens in the editor and is only saved when the user saves it.
 */
object EntryClone {

    /**
     * A new login with the same name, website, group, tags, icon, categories and Auto-Type sequence. Username,
     * email, password, one-time code, notes, expiry, SSH key and passkey are left empty. Custom fields keep their
     * names; hidden ones (PINs, answers) lose their values, visible ones keep them.
     */
    fun login(source: PasswordView, now: LocalDateTime = LocalDateTime.now()): PasswordView = source.copy(
        id = UUID.randomUUID(),
        username = "",
        email = "",
        password = "",
        totp = "",
        notes = "",
        expires = null,
        favorite = false,
        created = now,
        updated = now,
        readable = true,
        customFields = source.customFields
            .filterNot { Passkey.isPasskeyField(it.name) }
            .map { if (it.protected) it.copy(value = "") else it },
        sshAgent = null,
    )

    /** A new card for the same holder and bank (name and owner kept; number, CVC, PIN, expiry and notes cleared). */
    fun card(source: CreditCardView, now: LocalDateTime = LocalDateTime.now()): CreditCardView = source.copy(
        id = UUID.randomUUID(),
        number = "",
        cvc = "",
        pin = "",
        expiryDate = "",
        notes = "",
        favorite = false,
        created = now,
        updated = now,
        readable = true,
    )

    /** A copy of the note to use as a template, titled "… (copy)". */
    fun note(source: NoteView, now: LocalDateTime = LocalDateTime.now()): NoteView = source.copy(
        id = UUID.randomUUID(),
        title = "${source.title} (copy)",
        favorite = false,
        created = now,
        updated = now,
        readable = true,
    )
}
