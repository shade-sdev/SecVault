package core.platform

import core.windows.WindowsAuth
import org.jvnet.libpam.PAM
import org.jvnet.libpam.PAMException
import java.io.File

/** The operating system SecVault runs on, for wording and for picking platform features. */
object Platform {
    private val osName = System.getProperty("os.name").orEmpty()
    val isWindows = osName.startsWith("Windows")
    val isMac = osName.startsWith("Mac") || osName.startsWith("Darwin")
    val isLinux = !isWindows && !isMac

    /** "Windows", "macOS" or "Linux", as in "Windows password". */
    val name: String = when {
        isWindows -> "Windows"
        isMac -> "macOS"
        else -> "Linux"
    }
}

/**
 * Checks the user's operating system account password: Windows uses LogonUser, macOS and Linux use PAM.
 *
 * On macOS and Linux an unprivileged program may only check the password of the account it runs as, so the
 * sign-in name must be that account.
 */
object OsAuth {

    sealed class AuthResult {
        data object Success : AuthResult()
        data class Failure(val message: String) : AuthResult()
    }

    /**
     * The sign-in name of the account SecVault runs as, in the form [authenticate] accepts: `user` for a local
     * account (Windows' own account name, which can differ from the profile folder name) or `DOMAIN\user` on a
     * domain. Shown pre-filled so people don't have to know it.
     */
    fun currentAccountName(): String {
        if (Platform.isWindows) WindowsAuth.currentAccountName()?.let { return it }
        return System.getProperty("user.name").orEmpty()
    }

    /**
     * Checks the password of [username]. An empty [password] is accepted when that account really has no
     * password (only for the account SecVault runs as): the check follows whatever the account has today, so
     * once a password is set it is asked for again.
     */
    fun authenticate(username: String, password: String): AuthResult {
        if (Platform.isWindows) {
            return when (val result = WindowsAuth.authenticate(username, password)) {
                WindowsAuth.AuthResult.Success -> AuthResult.Success
                is WindowsAuth.AuthResult.Failure -> AuthResult.Failure(result.message)
            }
        }
        val name = username.trim()
        if (name.isEmpty()) return AuthResult.Failure("Enter your ${Platform.name} username.")
        val currentUser = System.getProperty("user.name").orEmpty()
        if (name != currentUser) {
            return AuthResult.Failure("Use the ${Platform.name} account you're signed in with ($currentUser).")
        }
        return pamAuthenticate(name, password)
    }

    private fun pamAuthenticate(username: String, password: String): AuthResult {
        val pam = try {
            PAM(pamService())
        } catch (e: PAMException) {
            return AuthResult.Failure("${Platform.name} sign-in isn't available: ${e.message}")
        } catch (e: LinkageError) {
            return AuthResult.Failure("${Platform.name} sign-in isn't available (PAM library not found).")
        }
        return try {
            pam.authenticate(username, password)
            AuthResult.Success
        } catch (e: PAMException) {
            AuthResult.Failure(
                if (password.isEmpty()) "Your ${Platform.name} account has a password. Enter it to continue."
                else "Invalid username or password. Use your ${Platform.name} account password."
            )
        } finally {
            pam.dispose()
        }
    }

    /**
     * The PAM service to authenticate against: macOS has one meant for checking passwords; Linux distributions
     * differ, so use the first of the usual ones that exists.
     */
    private fun pamService(): String {
        if (Platform.isMac) return "chkpasswd"
        return listOf("login", "system-auth", "common-auth", "passwd").firstOrNull { File("/etc/pam.d", it).isFile } ?: "login"
    }
}
