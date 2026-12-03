package core.models.dto

import repository.user.User

/**
 * Values to store for a note. Title and content must already be encrypted.
 */
data class NoteDto(
    val user: User,
    val title: String,
    val content: String,
    val favorite: Boolean = false,
    val deleted: Boolean = false
)
