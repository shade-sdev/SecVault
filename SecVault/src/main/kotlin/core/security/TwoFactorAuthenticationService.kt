package core.security

import com.atlassian.onetime.model.TOTPSecret
import com.atlassian.onetime.service.RandomSecretProvider

/**
 * Generates the per-user TOTP secret stored with each account.
 *
 * Sign-in uses Windows credentials, so the secret is not currently used to verify codes; it is kept so the
 * users table stays compatible and a second factor can be added later.
 */
class TwoFactorAuthenticationService {

    fun generateSecretKey(): TOTPSecret {
        return RandomSecretProvider().generateSecret()
    }

}
