package core.service

import core.ProfileState
import core.models.Result
import core.security.SecurityContext
import org.koin.java.KoinJavaComponent.getKoin
import repository.google.GoogleDriveConfigRepository
import repository.user.UserRepository

/**
 * The account email and the address Google Drive backups are shared with are the same address. Changing it in
 * either place (Profile, or "Share backups with" in Settings) updates both.
 */
object AccountEmail {

    val REGEX = Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""")

    /**
     * Saves [email] as the account email and, when Google Drive backup is set up, as the share address.
     * [shareRequired] makes a missing backup setup an error (for Settings); the Profile page just skips it.
     */
    suspend fun update(email: String, shareRequired: Boolean = false): Result<String> {
        val address = email.trim()
        if (!REGEX.matches(address)) return Result.Error("Enter a valid email address.")
        val user = SecurityContext.authenticatedUser ?: return Result.Error("Sign in first.")
        val userId = user.id.value

        val share = getKoin().get<GoogleDriveConfigRepository>().updateShareEmail(userId, address)
        if (share is Result.Error && shareRequired) return Result.Error(share.message)

        if (user.email != address) {
            when (val saved = getKoin().get<UserRepository>().updateUser(user) { this.email = address }) {
                is Result.Error -> return Result.Error(
                    if (saved.message.contains("unique", ignoreCase = true)) "Another account on this vault already uses $address." else saved.message
                )
                is Result.Success -> SecurityContext.setAuthenticatedUser(saved.data)
            }
        }
        ProfileState.email = address
        return Result.Success(address)
    }
}
