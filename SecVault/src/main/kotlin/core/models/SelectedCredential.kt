package core.models

import core.models.view.CreditCardView
import core.models.view.NoteView
import core.models.view.PasswordView
import java.util.*

/**
 * The entry shown in the details panel. At most one of the three is set.
 */
data class SelectedCredential(
    val password: PasswordView? = null,
    val creditCard: CreditCardView? = null,
    val note: NoteView? = null
) {

    fun getTitle(): String = when {
        password != null -> password.name.ifBlank { "(unreadable)" }
        creditCard != null -> creditCard.name.ifBlank { "(unreadable)" }
        note != null -> note.title.ifBlank { "(unreadable)" }
        else -> ""
    }

    fun getDescription(): String = when {
        password != null -> password.email.ifBlank { password.username }
        creditCard != null -> creditCard.maskedNumber
        note != null -> note.preview
        else -> ""
    }

    fun isSelected(): Boolean = getId() != null

    fun isFavorite(): Boolean = password?.favorite ?: creditCard?.favorite ?: note?.favorite ?: false

    fun getId(): UUID? = password?.id ?: creditCard?.id ?: note?.id

}
