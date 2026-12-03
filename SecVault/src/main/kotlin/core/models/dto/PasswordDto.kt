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
    var autoType: String? = null
)