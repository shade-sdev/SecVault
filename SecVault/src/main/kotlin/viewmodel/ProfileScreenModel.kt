package viewmodel

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import core.ProfileState
import core.models.Result
import core.models.UiState
import core.security.SecurityContext
import core.service.AccountEmail
import core.service.ProfileImages
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import repository.user.UserProfile
import repository.user.UserProfileRepository

/**
 * Profile page: name and email are saved with "Save"; the picture, background image and its look are saved as
 * soon as they're chosen, so the app shows them straight away.
 */
class ProfileScreenModel(
    private val profiles: UserProfileRepository,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ScreenModel {

    private val _name = MutableStateFlow(ProfileState.profile.displayName.orEmpty())
    val name: StateFlow<String> = _name.asStateFlow()

    private val _email = MutableStateFlow(ProfileState.email.ifBlank { SecurityContext.authenticatedUser?.email.orEmpty() })
    val email: StateFlow<String> = _email.asStateFlow()

    private val _state = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val state: StateFlow<UiState<Unit>> = _state.asStateFlow()

    /** True while a picture is being prepared or saved. */
    private val _working = MutableStateFlow(false)
    val working: StateFlow<Boolean> = _working.asStateFlow()

    val detailsChanged: Boolean
        get() = _name.value.trim() != ProfileState.profile.displayName.orEmpty() || _email.value.trim() != ProfileState.email

    fun onNameChange(value: String) { _name.value = value.take(60) }
    fun onEmailChange(value: String) { _email.value = value }

    fun saveDetails() {
        screenModelScope.launch(dispatcher) {
            _state.value = UiState.Loading
            if (_email.value.trim() != ProfileState.email) {
                when (val result = AccountEmail.update(_email.value)) {
                    is Result.Error -> { _state.value = UiState.Error(result.message); return@launch }
                    is Result.Success -> _email.value = result.data
                }
            }
            persist(ProfileState.profile.copy(displayName = _name.value.trim().ifEmpty { null }), "Profile saved")
        }
    }

    fun setAvatar(bytes: ByteArray) = image("Profile picture updated") { ProfileState.profile.copy(avatar = ProfileImages.avatar(bytes)) }
    fun removeAvatar() = image("Profile picture removed") { ProfileState.profile.copy(avatar = null) }
    fun setBackground(bytes: ByteArray) = image("Background updated") { ProfileState.profile.copy(background = ProfileImages.background(bytes)) }
    fun removeBackground() = image("Background removed") { ProfileState.profile.copy(background = null) }

    /** While a slider is dragged: shown at once, saved by [saveLook]. */
    fun previewLook(opacity: Float, blur: Int) = ProfileState.preview(opacity.coerceIn(0.1f, 0.8f), blur.coerceIn(0, 40))

    fun saveLook() {
        screenModelScope.launch(dispatcher) { persist(ProfileState.profile, null) }
    }

    fun resetLook() {
        previewLook(UserProfile.DEFAULT_OPACITY, UserProfile.DEFAULT_BLUR)
        saveLook()
    }

    fun clearState() { _state.value = UiState.Idle }

    private fun image(done: String, change: () -> UserProfile) {
        screenModelScope.launch(dispatcher) {
            _working.value = true
            try {
                val updated = withContext(Dispatchers.Default) { change() }
                persist(updated, done)
            } catch (e: IllegalArgumentException) {
                _state.value = UiState.Error(e.message ?: "That image can't be used.")
            } finally {
                _working.value = false
            }
        }
    }

    private suspend fun persist(profile: UserProfile, done: String?) {
        val userId = SecurityContext.getUserId ?: return
        when (val result = profiles.save(userId, profile)) {
            is Result.Success -> {
                withContext(Dispatchers.Main) { ProfileState.show(result.data) }
                _state.value = if (done != null) UiState.Success(Unit, done) else UiState.Idle
            }
            is Result.Error -> _state.value = UiState.Error(result.message)
        }
    }
}
