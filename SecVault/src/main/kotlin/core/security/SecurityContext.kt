package core.security

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.auth.oauth2.GoogleCredentials
import com.google.auth.oauth2.ServiceAccountCredentials
import repository.user.User
import java.util.*

/**
 * SecurityContext is a singleton object that manages the authenticated user state.
 * It provides methods to set, get, and clear the authenticated user.
 */
object SecurityContext {

    private var currentUser by mutableStateOf<User?>(null)
    private var credential by mutableStateOf<GoogleCredentials?>(null)

    /**
     * Gets the authenticated user.
     * @return The authenticated user, or null if no user is authenticated.
     */
    val authenticatedUser: User?
        get() = this.currentUser

    val getUserId: UUID?
        get() = this.currentUser?.id?.value

    val getGoogleCredential: GoogleCredentials?
        get() = this.credential

    /**
     * The Google service account used for backups, shown in Settings.
     */
    val getGoogleAccountDisplayName: String?
        get() = (this.credential as? ServiceAccountCredentials)?.clientEmail

    /**
     * Sets the authenticated user.
     * @param user The user to set as authenticated.
     */
    fun setAuthenticatedUser(user: User?) {
        this.currentUser = user
    }

    fun setGoogleCredential(credential: GoogleCredentials) {
        this.credential = credential
    }

    /**
     * Checks if a user is authenticated.
     * @return True if a user is authenticated, false otherwise.
     */
    val isAuthenticated: Boolean
        get() = this.currentUser != null

    /**
     * Clears the authenticated user.
     */
    fun clearAuthenticatedUser() {
        this.currentUser = null
    }

}