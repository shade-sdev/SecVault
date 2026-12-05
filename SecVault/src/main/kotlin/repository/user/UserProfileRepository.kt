package repository.user

import core.models.Result
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.javatime.datetime
import java.util.*

object UserProfileTable : Table("user_profile") {
    val user = reference("user_id", UsersTable, onDelete = ReferenceOption.CASCADE)
    val displayName = text("display_name").nullable()
    val avatar = binary("avatar").nullable()
    val background = binary("background").nullable()
    val backgroundOpacity = float("background_opacity").default(UserProfile.DEFAULT_OPACITY)
    val backgroundBlur = integer("background_blur").default(UserProfile.DEFAULT_BLUR)
    val updated = datetime("updated_date_time").nullable()
    override val primaryKey = PrimaryKey(user)
}

/** What the user chose to show: a display name, a profile picture and a background image and its look. */
data class UserProfile(
    val displayName: String? = null,
    val avatar: ByteArray? = null,
    val background: ByteArray? = null,
    /** How strongly the background image shows through, 0.1–0.8. */
    val backgroundOpacity: Float = DEFAULT_OPACITY,
    /** Background blur in dp, 0–40: the frosted-glass look. */
    val backgroundBlur: Int = DEFAULT_BLUR,
) {
    companion object {
        const val DEFAULT_OPACITY = 0.45f
        const val DEFAULT_BLUR = 18
    }

    override fun equals(other: Any?) = other is UserProfile && displayName == other.displayName &&
            avatar.contentEquals(other.avatar) && background.contentEquals(other.background) &&
            backgroundOpacity == other.backgroundOpacity && backgroundBlur == other.backgroundBlur

    override fun hashCode() = listOf(displayName, avatar?.contentHashCode(), background?.contentHashCode(), backgroundOpacity, backgroundBlur).hashCode()
}

interface UserProfileRepository {
    suspend fun find(userId: UUID): Result<UserProfile>
    suspend fun save(userId: UUID, profile: UserProfile): Result<UserProfile>
}
