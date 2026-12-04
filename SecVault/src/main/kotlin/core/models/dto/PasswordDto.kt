package core.models.dto

import repository.user.User

data class PasswordDto(
    var userName: String?,
    var email: String?,
    var password: String,
    var name: String,
    var website: String?,
    var icon: String?,
    var passwordCategory: String?,
    var user: User,
    /** TOTP secret or otpauth:// link. */
    var totp: String? = null,
    /** Custom Auto-Type sequence; null uses the default. */
    var autoType: String? = null,
    var notes: String? = null,
    /** Expiry date as yyyy-MM-dd. */
    var expires: String? = null,
    /** Custom fields as JSON (see [core.service.CustomFields]). */
    var customFields: String? = null,
    /** Group path such as "Work/Servers". */
    var groupPath: String? = null,
    /** Comma-separated tags. */
    var tags: String? = null,
    /** Entry icon key. */
    var entryIcon: String? = null,
    /** SSH agent settings as JSON. */
    var sshAgent: String? = null
)