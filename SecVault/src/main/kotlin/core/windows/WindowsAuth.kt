package core.windows

import com.sun.jna.platform.win32.*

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

    /**
     * The account SecVault runs as: `user` for a local account, `DOMAIN\user` for a domain one. Null if Windows
     * can't say. This is the account name Windows signs in with, which for a Microsoft account is not the email
     * and can differ from the profile folder name (`user.name`).
     */
    fun currentAccountName(): String? = try {
        val sam = Secur32Util.getUserNameEx(Secur32.EXTENDED_NAME_FORMAT.NameSamCompatible)
        val domain = sam.substringBefore('\\', "")
        val user = sam.substringAfter('\\')
        when {
            user.isBlank() -> null
            domain.isEmpty() || domain.equals(Kernel32Util.getComputerName(), ignoreCase = true) -> user
            else -> sam
        }
    } catch (e: Exception) {
        null
    } catch (e: LinkageError) {
        null
    }

    /** True if [identity] is the account SecVault runs as. */
    private fun isCurrentAccount(identity: Identity): Boolean {
        val current = currentAccountName()?.let(::parseIdentity) ?: return false
        if (!identity.user.equals(current.user, ignoreCase = true)) return false
        val local = setOf(".", Kernel32Util.getComputerName().uppercase())
        val a = identity.domain?.uppercase() ?: return false
        val b = current.domain?.uppercase() ?: return false
        return a == b || (a in local && b in local)
    }

    fun authenticate(username: String, password: String): AuthResult {
        val identity = parseIdentity(username)
        if (identity.user.isBlank()) return AuthResult.Failure("Enter your Windows username.")
        if (password.isEmpty()) return authenticateWithoutPassword(identity)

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

    /**
     * Sign-in for an account with no Windows password. Windows refuses blank passwords outside the logon screen
     * ("Limit local account use of blank passwords to console logon only"), and it reports that refusal,
     * ERROR_ACCOUNT_RESTRICTION, only after the blank password matched. So either answer means the account has no
     * password; ERROR_LOGON_FAILURE means it has one. Only the account SecVault runs as is let in this way.
     */
    private fun authenticateWithoutPassword(identity: Identity): AuthResult {
        if (!isCurrentAccount(identity)) {
            return AuthResult.Failure("Enter the Windows password for ${identity.user}.")
        }
        val handle = WinNT.HANDLEByReference()
        val ok = Advapi32.INSTANCE.LogonUser(
            identity.user, identity.domain, "",
            WinBase.LOGON32_LOGON_INTERACTIVE, WinBase.LOGON32_PROVIDER_DEFAULT, handle
        )
        if (ok) {
            Kernel32.INSTANCE.CloseHandle(handle.value)
            return AuthResult.Success
        }
        return when (val error = Kernel32.INSTANCE.GetLastError()) {
            WinError.ERROR_ACCOUNT_RESTRICTION -> AuthResult.Success
            WinError.ERROR_LOGON_FAILURE -> AuthResult.Failure("Your Windows account has a password. Enter it to continue.")
            else -> AuthResult.Failure(messageFor(error))
        }
    }

    private fun messageFor(error: Int): String = when (error) {
        WinError.ERROR_LOGON_FAILURE ->
            "Invalid username or password. Use your Windows account password (not a Windows Hello PIN)."
        WinError.ERROR_ACCOUNT_LOCKED_OUT -> "This Windows account is locked out."
        WinError.ERROR_ACCOUNT_DISABLED -> "This Windows account is disabled."
        WinError.ERROR_PASSWORD_EXPIRED, WinError.ERROR_PASSWORD_MUST_CHANGE ->
            "Your Windows password has expired. Change it in Windows, then try again."
        WinError.ERROR_LOGON_TYPE_NOT_GRANTED -> "This account isn't allowed to sign in on this PC."
        WinError.ERROR_ACCOUNT_RESTRICTION -> "This Windows account has sign-in restrictions (for example allowed hours or PCs)."
        else -> "Windows sign-in failed (error $error)."
    }

}
