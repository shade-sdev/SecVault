package core.windows

import com.sun.jna.platform.win32.Advapi32
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinError
import com.sun.jna.platform.win32.WinNT

/**
 * Verifies Windows account credentials with LogonUser.
 *
 * Accepted sign-in names:
 * - `user` (local account on this PC)
 * - `DOMAIN\user` (domain account)
 * - `user@domain.com` (domain UPN or Microsoft account email)
 *
 * Windows Hello PINs and biometrics are not passwords and cannot be verified this way.
 */
object WindowsAuth {

    sealed class AuthResult {
        data object Success : AuthResult()
        data class Failure(val message: String) : AuthResult()
    }

    /** A sign-in name split into the user and domain arguments LogonUser expects. */
    data class Identity(val user: String, val domain: String?)

    fun parseIdentity(username: String): Identity {
        val name = username.trim()
        return when {
            '\\' in name -> Identity(name.substringAfter('\\'), name.substringBefore('\\').ifBlank { "." })
            '@' in name -> Identity(name, null) // UPN: the domain must be null
            else -> Identity(name, ".")
        }
    }

    fun authenticate(username: String, password: String): AuthResult {
        val identity = parseIdentity(username)
        if (identity.user.isBlank()) return AuthResult.Failure("Enter your Windows username.")

        val handle = WinNT.HANDLEByReference()
        val ok = Advapi32.INSTANCE.LogonUser(
            identity.user,
            identity.domain,
            password,
            WinBase.LOGON32_LOGON_INTERACTIVE,
            WinBase.LOGON32_PROVIDER_DEFAULT,
            handle
        )

        if (ok) {
            Kernel32.INSTANCE.CloseHandle(handle.value)
            return AuthResult.Success
        }

        return AuthResult.Failure(messageFor(Kernel32.INSTANCE.GetLastError()))
    }

    private fun messageFor(error: Int): String = when (error) {
        WinError.ERROR_LOGON_FAILURE ->
            "Invalid username or password. Use your Windows account password (not a Windows Hello PIN)."
        WinError.ERROR_ACCOUNT_LOCKED_OUT -> "This Windows account is locked out."
        WinError.ERROR_ACCOUNT_DISABLED -> "This Windows account is disabled."
        WinError.ERROR_PASSWORD_EXPIRED, WinError.ERROR_PASSWORD_MUST_CHANGE ->
            "Your Windows password has expired. Change it in Windows, then try again."
        WinError.ERROR_LOGON_TYPE_NOT_GRANTED -> "This account isn't allowed to sign in on this PC."
        WinError.ERROR_ACCOUNT_RESTRICTION -> "Account restriction: accounts with a blank password can't be used."
        else -> "Windows sign-in failed (error $error)."
    }

}
