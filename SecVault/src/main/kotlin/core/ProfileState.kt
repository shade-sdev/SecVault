package core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import core.models.Result
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import org.koin.java.KoinJavaComponent.getKoin
import repository.user.UserProfile
import repository.user.UserProfileRepository
import java.util.*

/**
 * The signed-in user's profile as the UI shows it: name, email, picture and window background. Compose state,
 * so the sidebar, the window background and the Profile page update together when it changes.
 */
object ProfileState {

    var userId by mutableStateOf<UUID?>(null)
        private set
    var profile by mutableStateOf(UserProfile())
        private set
    var email by mutableStateOf("")
    var avatar by mutableStateOf<ImageBitmap?>(null)
        private set
    var background by mutableStateOf<ImageBitmap?>(null)
        private set

    /** Loads the profile of [id] (or clears it when null). Called when someone signs in or out. */
    suspend fun load(id: UUID?, accountEmail: String) {
        if (id == null) {
            clear()
            return
        }
        val loaded = withContext(Dispatchers.IO) {
            (getKoin().get<UserProfileRepository>().find(id) as? Result.Success)?.data
        } ?: UserProfile()
        userId = id
        email = accountEmail
        show(loaded)
    }

    /** Shows [updated] right away (decoding only the pictures that changed). */
    suspend fun show(updated: UserProfile) {
        val old = profile
        if (!updated.avatar.contentEquals(old.avatar) || avatar == null) avatar = decode(updated.avatar)
        if (!updated.background.contentEquals(old.background) || background == null) background = decode(updated.background)
        profile = updated
    }

    /** Live preview while dragging the background sliders; not saved. */
    fun preview(opacity: Float, blur: Int) {
        profile = profile.copy(backgroundOpacity = opacity, backgroundBlur = blur)
    }

    fun clear() {
        userId = null
        profile = UserProfile()
        email = ""
        avatar = null
        background = null
    }

    private suspend fun decode(bytes: ByteArray?): ImageBitmap? = bytes?.let {
        withContext(Dispatchers.Default) { runCatching { Image.makeFromEncoded(it).toComposeImageBitmap() }.getOrNull() }
    }
}
