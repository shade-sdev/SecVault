package viewmodel

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import core.AppState
import core.models.FormType
import core.models.Result
import core.models.UiState
import core.models.dto.CreditCardDto
import core.models.dto.NoteDto
import core.models.dto.PasswordDto
import core.security.SecurityContext
import core.service.VaultMapper
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import repository.creditcard.CreditCardRepository
import repository.note.NoteRepository
import repository.password.PasswordRepository
import repository.user.User
import repository.user.UserRepository
import java.util.*

/**
 * Creates and updates entries. Forms hand over plain values; everything is encrypted here before it is stored.
 */
class PasswordMgntScreenModel(
    private val passwordRepository: PasswordRepository,
    private val creditCardRepository: CreditCardRepository,
    private val noteRepository: NoteRepository,
    private val userRepository: UserRepository,
    private val appState: AppState,
    private val vaultMapper: VaultMapper,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) : ScreenModel {

    private val _passwordState = MutableStateFlow<UiState<Boolean>>(UiState.Idle)
    val passwordState: StateFlow<UiState<Boolean>> = _passwordState.asStateFlow()

    fun savePassword(id: UUID?, password: PasswordDto, formType: FormType) {
        saveOrUpdate(id, formType, passwordRepository::save, passwordRepository::update) {
            // Encrypt a copy so the form keeps its plain values if the save is retried.
            password.copy(
                userName = vaultMapper.encryptOptional(password.userName),
                email = vaultMapper.encryptOptional(password.email?.trim()?.lowercase()),
                password = vaultMapper.encrypt(password.password),
                name = vaultMapper.encrypt(password.name.trim()),
                website = vaultMapper.encryptOptional(password.website),
                icon = vaultMapper.encryptOptional(password.icon),
                passwordCategory = vaultMapper.encryptOptional(password.passwordCategory),
                totp = vaultMapper.encryptOptional(password.totp?.trim()),
                autoType = vaultMapper.encryptOptional(password.autoType?.trim()),
                notes = vaultMapper.encryptOptional(password.notes),
                expires = vaultMapper.encryptOptional(password.expires?.trim()),
                customFields = vaultMapper.encryptOptional(password.customFields),
                groupPath = vaultMapper.encryptOptional(password.groupPath?.let { core.service.Groups.normalize(it) }),
                tags = vaultMapper.encryptOptional(password.tags?.let { core.service.Tags.format(core.service.Tags.parse(it)) }),
                entryIcon = vaultMapper.encryptOptional(password.entryIcon),
                sshAgent = vaultMapper.encryptOptional(password.sshAgent)
            )
        }
    }

    fun saveCreditCard(id: UUID?, creditCardDto: CreditCardDto, formType: FormType) {
        saveOrUpdate(id, formType, creditCardRepository::save, creditCardRepository::update) {
            creditCardDto.copy(
                name = vaultMapper.encrypt(creditCardDto.name.trim()),
                number = vaultMapper.encrypt(creditCardDto.number),
                cvc = vaultMapper.encryptOptional(creditCardDto.cvc),
                pin = vaultMapper.encryptOptional(creditCardDto.pin),
                expiryDate = vaultMapper.encrypt(creditCardDto.expiryDate),
                notes = vaultMapper.encryptOptional(creditCardDto.notes)
            )
        }
    }

    fun saveNote(id: UUID?, title: String, content: String, formType: FormType) {
        val user = SecurityContext.authenticatedUser
        if (user == null) {
            _passwordState.value = UiState.Error("No authenticated user.")
            return
        }
        saveOrUpdate(id, formType, noteRepository::save, noteRepository::update) {
            NoteDto(user, vaultMapper.encrypt(title.trim()), vaultMapper.encrypt(content))
        }
    }

    /** Existing group paths and tags, for suggestions in the editor. */
    suspend fun groupAndTagSuggestions(): Pair<List<String>, List<String>> {
        val userId = SecurityContext.getUserId ?: return emptyList<String>() to emptyList()
        if (!appState.isMasterPasswordPresent()) return emptyList<String>() to emptyList()
        val views = (passwordRepository.findAllByUserId(userId) as? Result.Success)?.data.orEmpty().map(vaultMapper::toView)
        val groups = views.flatMap { core.service.Groups.withParents(it.group) }.distinctBy { it.lowercase() }.sortedWith(String.CASE_INSENSITIVE_ORDER)
        val tags = views.flatMap { it.tags }.distinctBy { it.lowercase() }.sortedWith(String.CASE_INSENSITIVE_ORDER)
        return groups to tags
    }

    /** Names of the files attached to a login. */
    suspend fun attachmentNames(id: UUID?): List<String> {
        if (id == null || !appState.isMasterPasswordPresent()) return emptyList()
        return (passwordRepository.findAttachments(id) as? Result.Success)?.data.orEmpty()
            .map(vaultMapper::toView).filter { it.readable }.map { it.name }
    }

    fun fetchUsers(): List<User> {
        return userRepository.findAll()
    }

    fun clearError() {
        _passwordState.value = UiState.Idle
    }

    private fun <T> saveOrUpdate(
        id: UUID?,
        formType: FormType,
        saveAction: suspend (T) -> Result<Boolean>,
        updateAction: suspend (UUID, String, T) -> Result<Boolean>,
        encrypt: () -> T
    ) {
        screenModelScope.launch(dispatcher) {
            _passwordState.value = UiState.Loading

            if (!appState.isMasterPasswordPresent()) {
                _passwordState.value = UiState.Error("The vault is locked. Enter your master password first.")
                return@launch
            }

            val result = try {
                val dto = encrypt()
                when (formType) {
                    FormType.CREATION -> saveAction(dto)
                    FormType.MODIFIATION -> updateAction(id!!, appState.userName, dto)
                }
            } catch (e: Exception) {
                Result.Error("Could not save: ${e.message}")
            }

            _passwordState.value = when (result) {
                is Result.Success -> UiState.Success(result.data)
                is Result.Error -> UiState.Error(result.message)
            }
        }
    }

}
