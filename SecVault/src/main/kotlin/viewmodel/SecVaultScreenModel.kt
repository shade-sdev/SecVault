package viewmodel

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import core.AppState
import core.external.google.GoogleAuthManager
import core.job.BackupJob
import core.models.*
import core.models.view.VaultListEntry
import core.security.AuthenticationManager
import core.security.SecurityContext
import core.service.VaultMapper
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch
import org.slf4j.Logger
import repository.creditcard.CreditCardRepository
import repository.note.NoteRepository
import repository.password.PasswordRepository
import java.util.*

class SecVaultScreenModel(
    private val passwordRepository: PasswordRepository,
    private val creditCardRepository: CreditCardRepository,
    private val noteRepository: NoteRepository,
    private val authenticationManager: AuthenticationManager,
    private val googleAuthManager: GoogleAuthManager,
    private val backupJob: BackupJob,
    private val appState: AppState,
    private val vaultMapper: VaultMapper,
    private val logger: Logger,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) : ScreenModel {

    private val eventChannel = Channel<SecVaultEvent>(Channel.BUFFERED)

    private val _secVaultState = MutableStateFlow<UiState<Any>>(UiState.Idle)
    val secVaultState: StateFlow<UiState<Any>> = _secVaultState.asStateFlow()

    private val _warning = MutableStateFlow<String?>(null)
    /** One-off warning to show as a toast (for example, entries that could not be decrypted). */
    val warning: StateFlow<String?> = _warning.asStateFlow()

    private val _menuItems = MutableStateFlow(DefaultMenuItem.entries.toList())
    val menuItems: StateFlow<List<DefaultMenuItem>> = _menuItems.asStateFlow()

    private val _selectedMenuItem = MutableStateFlow(_menuItems.value.first())
    val selectedMenuItem: StateFlow<DefaultMenuItem> = _selectedMenuItem.asStateFlow()

    private val _sortItems = MutableStateFlow(CredentialSort.entries.toList())
    val sortItems: StateFlow<List<CredentialSort>> = _sortItems.asStateFlow()

    private val _selectedSortItem = MutableStateFlow(sortItems.value.first())
    val selectedSortItem: StateFlow<CredentialSort> = _selectedSortItem.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    /** All entries of the selected type, sorted; [entries] is this list filtered by the search query. */
    private var allEntries: List<VaultListEntry> = emptyList()

    private val _entries = MutableStateFlow<List<VaultListEntry>>(emptyList())
    val entries: StateFlow<List<VaultListEntry>> = _entries.asStateFlow()

    private val _selectedCredential = MutableStateFlow(SelectedCredential())
    val selectedCredential: StateFlow<SelectedCredential> = _selectedCredential.asStateFlow()

    private val _showDeleted = MutableStateFlow(false)
    /** True while the list shows Recently deleted entries instead of the live ones. */
    val showDeleted: StateFlow<Boolean> = _showDeleted.asStateFlow()

    private val _favoritesOnly = MutableStateFlow(false)
    val favoritesOnly: StateFlow<Boolean> = _favoritesOnly.asStateFlow()

    private val _counts = MutableStateFlow<Map<DefaultMenuItem, Int>>(emptyMap())
    /** Number of live entries per type, for the sidebar. */
    val counts: StateFlow<Map<DefaultMenuItem, Int>> = _counts.asStateFlow()

    private val _passwordReuse = MutableStateFlow<Map<UUID, Int>>(emptyMap())
    /** For each password entry, how many other entries use the same password. */
    val passwordReuse: StateFlow<Map<UUID, Int>> = _passwordReuse.asStateFlow()

    init {
        handleEvents()
        initGoogleAuth()
    }

    fun setFavoritesOnly(value: Boolean) {
        _favoritesOnly.value = value
        applySearch()
    }

    /** Moves the selection up or down the visible list (keyboard navigation). */
    fun moveSelection(delta: Int) {
        val list = _entries.value
        if (list.isEmpty()) return
        val current = list.indexOfFirst { it.id == _selectedCredential.value.getId() }
        val next = if (current < 0) (if (delta > 0) 0 else list.lastIndex) else (current + delta).coerceIn(0, list.lastIndex)
        loadSelectedCredential(list[next].id)
    }

    fun toggleDeleted() {
        _showDeleted.value = !_showDeleted.value
        _selectedCredential.value = SelectedCredential()
        onScreenShown()
    }

    fun selectMenuItem(item: DefaultMenuItem) {
        if (_selectedMenuItem.value != item) {
            _selectedCredential.value = SelectedCredential()
            _searchQuery.value = ""
        }
        _selectedMenuItem.value = item
        onScreenShown()
    }

    fun selectSortItem(item: CredentialSort) {
        _selectedSortItem.value = item
        allEntries = sort(allEntries)
        applySearch()
    }

    fun search(query: String) {
        _searchQuery.value = query
        applySearch()
    }

    fun clearError() {
        _secVaultState.value = UiState.Idle
    }

    fun clearWarning() {
        _warning.value = null
    }

    /**
     * Drops every decrypted value held by this screen. Called when the vault locks.
     */
    fun clearVault() {
        allEntries = emptyList()
        _entries.value = emptyList()
        _selectedCredential.value = SelectedCredential()
        _passwordReuse.value = emptyMap()
        _counts.value = emptyMap()
    }

    fun loadCredentials() {
        screenModelScope.launch(dispatcher) {
            val userId = SecurityContext.getUserId
            if (userId == null || !appState.isMasterPasswordPresent()) {
                clearVault()
                return@launch
            }

            _secVaultState.value = UiState.Loading
            val selectedId = _selectedCredential.value.getId()
            val deleted = _showDeleted.value

            val result: Result<List<VaultListEntry>> = when (_selectedMenuItem.value) {
                DefaultMenuItem.PASSWORDS -> passwordRepository.findAllByUserId(userId, includeDeleted = deleted).map { list ->
                    val views = list.filter { it.deleted == deleted }.map(vaultMapper::toView)
                    _passwordReuse.value = if (deleted) emptyMap() else reuseCounts(views.map { it.id to it.password })
                    views.map {
                        VaultListEntry(it.id, it.name, it.email.ifBlank { it.username }, it.favorite, it.created, it.updated, it.readable)
                    }
                }

                DefaultMenuItem.CREDIT_CARD -> creditCardRepository.findAllByUserId(userId, includeDeleted = deleted).map { list ->
                    list.filter { it.deleted == deleted }.map(vaultMapper::toView).map {
                        val description = if (it.isExpired) "${it.maskedNumber}  ·  Expired" else it.maskedNumber
                        VaultListEntry(it.id, it.name, description, it.favorite, it.created, it.updated, it.readable)
                    }
                }

                DefaultMenuItem.NOTES -> noteRepository.findAllByUserId(userId, includeDeleted = deleted).map { list ->
                    list.filter { it.deleted == deleted }.map(vaultMapper::toView).map {
                        VaultListEntry(it.id, it.title, it.preview, it.favorite, it.created, it.updated, it.readable)
                    }
                }
            }

            when (result) {
                is Result.Success -> {
                    allEntries = sort(result.data.map { it.copy(title = it.title.ifBlank { "(unreadable)" }) })
                    applySearch()
                    _secVaultState.value = UiState.Success("Loaded")

                    val unreadable = result.data.count { !it.readable }
                    if (unreadable > 0) {
                        _warning.value = "$unreadable ${if (unreadable == 1) "entry" else "entries"} could not be " +
                                "decrypted with this master password. They may have been saved with a different one."
                    }
                }

                is Result.Error -> {
                    clearVault()
                    _secVaultState.value = UiState.Error(result.message)
                }
            }

            refreshCounts(userId)

            selectedId?.takeIf { id -> allEntries.any { it.id == id } }?.let { loadSelectedCredential(it) }
                ?: run { _selectedCredential.value = SelectedCredential() }
        }
    }

    fun onScreenShown() {
        screenModelScope.launch(dispatcher) {
            eventChannel.send(SecVaultEvent.LoadCredentials)
        }
    }

    fun loadSelectedCredential(id: UUID) {
        screenModelScope.launch(dispatcher) {
            if (!appState.isMasterPasswordPresent()) return@launch

            val deleted = _showDeleted.value
            val selected: Result<SelectedCredential> = when (_selectedMenuItem.value) {
                DefaultMenuItem.PASSWORDS -> passwordRepository.findById(id, deleted).map { SelectedCredential(password = vaultMapper.toView(it)) }
                DefaultMenuItem.CREDIT_CARD -> creditCardRepository.findById(id, deleted).map { SelectedCredential(creditCard = vaultMapper.toView(it)) }
                DefaultMenuItem.NOTES -> noteRepository.findById(id, deleted).map { SelectedCredential(note = vaultMapper.toView(it)) }
            }

            when (selected) {
                is Result.Error -> _secVaultState.value = UiState.Error(selected.message)
                is Result.Success -> _selectedCredential.value = selected.data
            }
        }
    }

    fun favorite(id: UUID) {
        screenModelScope.launch(dispatcher) {
            val result = when (selectedMenuItem.value) {
                DefaultMenuItem.PASSWORDS -> passwordRepository.favorite(id, appState.userName)
                DefaultMenuItem.CREDIT_CARD -> creditCardRepository.favorite(id, appState.userName)
                DefaultMenuItem.NOTES -> noteRepository.favorite(id, appState.userName)
            }

            when (result) {
                is Result.Error -> _secVaultState.value = UiState.Error(result.message)
                is Result.Success -> onScreenShown()
            }
        }
    }

    fun delete(id: UUID) {
        screenModelScope.launch(dispatcher) {
            val result = when (selectedMenuItem.value) {
                DefaultMenuItem.PASSWORDS -> passwordRepository.delete(id, appState.userName)
                DefaultMenuItem.CREDIT_CARD -> creditCardRepository.delete(id, appState.userName)
                DefaultMenuItem.NOTES -> noteRepository.delete(id, appState.userName)
            }

            when (result) {
                is Result.Error -> _secVaultState.value = UiState.Error(result.message)
                is Result.Success -> {
                    _selectedCredential.value = SelectedCredential()
                    onScreenShown()
                }
            }
        }
    }

    /** Brings a deleted entry back. */
    fun restore(id: UUID) = changeAndReload {
        when (selectedMenuItem.value) {
            DefaultMenuItem.PASSWORDS -> passwordRepository.restore(id, appState.userName)
            DefaultMenuItem.CREDIT_CARD -> creditCardRepository.restore(id, appState.userName)
            DefaultMenuItem.NOTES -> noteRepository.restore(id, appState.userName)
        }
    }

    /** Removes a deleted entry for good. */
    fun purge(id: UUID) = changeAndReload {
        when (selectedMenuItem.value) {
            DefaultMenuItem.PASSWORDS -> passwordRepository.purge(id)
            DefaultMenuItem.CREDIT_CARD -> creditCardRepository.purge(id)
            DefaultMenuItem.NOTES -> noteRepository.purge(id)
        }
    }

    private fun changeAndReload(action: suspend () -> Result<Boolean>) {
        screenModelScope.launch(dispatcher) {
            when (val result = action()) {
                is Result.Error -> _secVaultState.value = UiState.Error(result.message)
                is Result.Success -> {
                    _selectedCredential.value = SelectedCredential()
                    onScreenShown()
                }
            }
        }
    }

    fun signOut() {
        clearVault()
        authenticationManager.logout()
    }

    suspend fun setMasterPassword(masterPassword: String): Result<Boolean> {
        return authenticationManager.setMasterPassword(masterPassword)
    }

    fun isMasterPasswordPresent(): Boolean {
        return appState.isMasterPasswordPresent()
    }

    fun lock() {
        appState.clearMasterPassword()
        clearVault()
    }

    suspend fun backupJob() {
        backupJob.start()
    }

    private fun sort(entries: List<VaultListEntry>): List<VaultListEntry> {
        val byTitle = compareBy<VaultListEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
        return when (_selectedSortItem.value) {
            CredentialSort.NAME -> entries.sortedWith(byTitle)
            CredentialSort.FAVORITE -> entries.sortedWith(compareByDescending<VaultListEntry> { it.favorite }.then(byTitle))
            CredentialSort.CREATED -> entries.sortedByDescending { it.created }
            CredentialSort.UPDATED -> entries.sortedByDescending { it.updated }
        }
    }

    private suspend fun refreshCounts(userId: UUID) {
        fun <T> Result<List<T>>.size() = (this as? Result.Success)?.data?.size ?: 0
        _counts.value = mapOf(
            DefaultMenuItem.PASSWORDS to passwordRepository.findAllByUserId(userId).size(),
            DefaultMenuItem.CREDIT_CARD to creditCardRepository.findAllByUserId(userId).size(),
            DefaultMenuItem.NOTES to noteRepository.findAllByUserId(userId).size(),
        )
    }

    private fun reuseCounts(passwords: List<Pair<UUID, String>>): Map<UUID, Int> {
        val counts = passwords.filter { it.second.isNotEmpty() }.groupingBy { it.second }.eachCount()
        return passwords.associate { (id, password) -> id to ((counts[password] ?: 1) - 1) }
    }

    private fun applySearch() {
        val query = _searchQuery.value.trim()
        _entries.value = allEntries
            .filter { !_favoritesOnly.value || it.favorite }
            .filter { query.isEmpty() || it.title.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true) }
    }

    private fun initGoogleAuth() {
        screenModelScope.launch(dispatcher) {
            googleAuthManager.authenticate()
            backupJob.start()
        }
    }

    private fun handleEvents() {
        screenModelScope.launch(dispatcher) {
            eventChannel.consumeAsFlow().collect { event ->
                when (event) {
                    is SecVaultEvent.LoadCredentials -> loadCredentials()
                }
            }
        }
    }

    private inline fun <T, R> Result<T>.map(transform: (T) -> R): Result<R> = when (this) {
        is Result.Success -> Result.Success(transform(data))
        is Result.Error -> this
    }

}
