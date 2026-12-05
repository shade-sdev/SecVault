package viewmodel

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import core.AppState
import core.external.google.GoogleAuthManager
import core.job.BackupJob
import core.models.*
import core.models.view.PasswordHistoryView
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

    private val _groups = MutableStateFlow<List<String>>(emptyList())
    /** Every login group path (parents included), sorted. */
    val groups: StateFlow<List<String>> = _groups.asStateFlow()

    private val _selectedGroup = MutableStateFlow<String?>(null)
    /** Group whose logins (and sub-groups' logins) the list shows; null shows all. */
    val selectedGroup: StateFlow<String?> = _selectedGroup.asStateFlow()

    private val _tags = MutableStateFlow<List<String>>(emptyList())
    /** Every tag used by a login, sorted. */
    val tags: StateFlow<List<String>> = _tags.asStateFlow()

    private val _selectedTag = MutableStateFlow<String?>(null)
    val selectedTag: StateFlow<String?> = _selectedTag.asStateFlow()

    private val _attachments = MutableStateFlow<List<core.models.view.AttachmentView>>(emptyList())
    /** Files attached to the selected login. */
    val attachments: StateFlow<List<core.models.view.AttachmentView>> = _attachments.asStateFlow()

    private val _history = MutableStateFlow<List<PasswordHistoryView>>(emptyList())
    /** Earlier versions of the selected login, newest first. */
    val history: StateFlow<List<PasswordHistoryView>> = _history.asStateFlow()

    private val _checked = MutableStateFlow<Set<UUID>>(emptySet())
    /**
     * Entries picked with Ctrl/Shift-click or the row check boxes, for bulk actions. Empty when only the single
     * [selectedCredential] is selected.
     */
    val checked: StateFlow<Set<UUID>> = _checked.asStateFlow()

    /** Where a Shift-click range starts. */
    private var anchor: UUID? = null

    init {
        handleEvents()
        initGoogleAuth()
    }

    fun selectGroup(group: String?) {
        _selectedGroup.value = group?.let { core.service.Groups.normalize(it) }?.ifEmpty { null }
        applySearch()
    }

    fun selectTag(tag: String?) {
        _selectedTag.value = if (_selectedTag.value.equals(tag, ignoreCase = true)) null else tag
        applySearch()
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
        clearChecked()
        _showDeleted.value = !_showDeleted.value
        _selectedCredential.value = SelectedCredential()
        onScreenShown()
    }

    fun selectMenuItem(item: DefaultMenuItem) {
        if (_selectedMenuItem.value != item) {
            clearChecked()
            _selectedCredential.value = SelectedCredential()
            _searchQuery.value = ""
            _selectedGroup.value = null
            _selectedTag.value = null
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
        _history.value = emptyList()
        _attachments.value = emptyList()
        _groups.value = emptyList()
        _tags.value = emptyList()
        clearChecked()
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
                    if (!deleted) {
                        _groups.value = views.flatMap { core.service.Groups.withParents(it.group) }
                            .distinctBy { it.lowercase() }.sortedWith(String.CASE_INSENSITIVE_ORDER)
                        _tags.value = views.flatMap { it.tags }.distinctBy { it.lowercase() }.sortedWith(String.CASE_INSENSITIVE_ORDER)
                    }
                    views.map {
                        VaultListEntry(
                            it.id, it.name, it.email.ifBlank { it.username }, it.favorite, it.created, it.updated, it.readable,
                            group = it.group, tags = it.tags, icon = it.icon
                        )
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
                    val ids = allEntries.mapTo(HashSet()) { it.id }
                    _checked.value = _checked.value.filterTo(LinkedHashSet()) { it in ids }.takeIf { it.size > 1 } ?: emptySet()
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

            val isLogin = _selectedMenuItem.value == DefaultMenuItem.PASSWORDS
            _history.value = if (isLogin && !deleted) {
                (passwordRepository.findHistory(id) as? Result.Success)?.data.orEmpty().map(vaultMapper::toView)
            } else emptyList()
            _attachments.value = if (isLogin) {
                (passwordRepository.findAttachments(id) as? Result.Success)?.data.orEmpty().map(vaultMapper::toView)
            } else emptyList()
        }
    }

    /** Puts an earlier version of the selected login back. */
    fun restoreVersion(id: UUID, historyId: UUID) {
        screenModelScope.launch(dispatcher) {
            when (val result = passwordRepository.restoreVersion(id, historyId, appState.userName)) {
                is Result.Error -> _secVaultState.value = UiState.Error(result.message)
                is Result.Success -> {
                    loadSelectedCredential(id)
                    onScreenShown()
                }
            }
        }
    }

    /** Asks for a file and attaches it, encrypted, to the selected login. */
    fun addAttachment(id: UUID, onDone: (String) -> Unit) {
        val file = core.FileDialogs.open("Attach a file") ?: return
        screenModelScope.launch(dispatcher) {
            val message = try {
                require(file.length() <= PasswordRepository.MAX_ATTACHMENT_BYTES) {
                    "${file.name} is larger than ${PasswordRepository.MAX_ATTACHMENT_BYTES / (1024 * 1024)} MB."
                }
                val bytes = file.readBytes()
                val encrypted = appState.encryptBytes(bytes)
                bytes.fill(0)
                when (val r = passwordRepository.addAttachment(id, vaultMapper.encrypt(file.name), file.length(), encrypted, appState.userName)) {
                    is Result.Success -> "${file.name} attached"
                    is Result.Error -> r.message
                }
            } catch (e: Exception) {
                e.message ?: "Could not attach ${file.name}."
            }
            loadSelectedCredential(id)
            onDone(message)
        }
    }

    /** Decrypts an attachment and writes it where the user chooses. */
    fun saveAttachment(attachmentId: UUID, name: String, onDone: (String) -> Unit) {
        val target = core.FileDialogs.save("Save attachment", name) ?: return
        screenModelScope.launch(dispatcher) {
            val message = when (val r = passwordRepository.attachmentData(attachmentId)) {
                is Result.Error -> r.message
                is Result.Success -> try {
                    val plain = appState.decryptBytes(r.data)
                    target.writeBytes(plain)
                    plain.fill(0)
                    "Saved ${target.name} (not encrypted)"
                } catch (e: Exception) {
                    "Could not save ${target.name}: ${e.message}"
                }
            }
            onDone(message)
        }
    }

    /** The decrypted contents of an attachment, or null if it can't be read. Callers should wipe the array. */
    suspend fun attachmentBytes(attachmentId: UUID): ByteArray? =
        (passwordRepository.attachmentData(attachmentId) as? Result.Success)?.data?.let { runCatching { appState.decryptBytes(it) }.getOrNull() }

    fun deleteAttachment(id: UUID, attachmentId: UUID) {
        screenModelScope.launch(dispatcher) {
            when (val r = passwordRepository.deleteAttachment(attachmentId, appState.userName)) {
                is Result.Error -> _secVaultState.value = UiState.Error(r.message)
                is Result.Success -> loadSelectedCredential(id)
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

    /**
     * A click on a list row. A plain click selects just that entry; Ctrl (Cmd on macOS) adds or removes it from
     * the multi-selection; Shift selects the range from the last clicked entry.
     */
    fun clickEntry(id: UUID, toggle: Boolean = false, range: Boolean = false) {
        val visible = _entries.value
        when {
            range -> {
                val from = visible.indexOfFirst { it.id == (anchor ?: _selectedCredential.value.getId()) }.takeIf { it >= 0 }
                val to = visible.indexOfFirst { it.id == id }
                if (from == null || to < 0) return clickEntry(id)
                val span = visible.subList(minOf(from, to), maxOf(from, to) + 1).map { it.id }
                val base = if (toggle) currentChecked() else emptySet()
                setChecked(base + span)
            }
            toggle -> {
                val current = currentChecked()
                setChecked(if (id in current) current - id else current + id)
                anchor = id
            }
            else -> {
                clearChecked()
                anchor = id
                loadSelectedCredential(id)
            }
        }
    }

    /** Checks every entry the list currently shows. */
    fun checkAllVisible() = setChecked(_entries.value.mapTo(LinkedHashSet()) { it.id })

    fun clearChecked() {
        _checked.value = emptySet()
    }

    /** The multi-selection, or the single selected entry when nothing is checked. */
    private fun currentChecked(): Set<UUID> =
        _checked.value.ifEmpty { setOfNotNull(_selectedCredential.value.getId()) }

    /** One checked entry is just a normal selection, so it shows in the details pane. */
    private fun setChecked(ids: Set<UUID>) {
        if (ids.size <= 1) {
            _checked.value = emptySet()
            ids.singleOrNull()?.let(::loadSelectedCredential) ?: run { _selectedCredential.value = SelectedCredential() }
        } else {
            _checked.value = ids
        }
    }

    /**
     * Runs [action] on every checked entry, then reloads and reports how it went through [onDone].
     * [verb] is the past tense for the message, e.g. "Moved to trash".
     */
    private fun bulk(verb: String, onDone: (String) -> Unit, action: suspend (UUID) -> Result<Boolean>) {
        val ids = _checked.value.toList()
        if (ids.isEmpty()) return
        val noun = when (_selectedMenuItem.value) {
            DefaultMenuItem.PASSWORDS -> "password"
            DefaultMenuItem.CREDIT_CARD -> "card"
            DefaultMenuItem.NOTES -> "note"
        }.let { if (ids.size == 1) it else it + "s" }
        screenModelScope.launch(dispatcher) {
            val failures = ids.map { action(it) }.filterIsInstance<Result.Error>()
            clearChecked()
            _selectedCredential.value = SelectedCredential()
            onScreenShown()
            onDone(
                if (failures.isEmpty()) "$verb ${ids.size} $noun"
                else "$verb ${ids.size - failures.size} of ${ids.size} $noun. ${failures.first().message}"
            )
        }
    }

    fun bulkFavorite(favorite: Boolean, onDone: (String) -> Unit) {
        val current = allEntries.associate { it.id to it.favorite }
        bulk(if (favorite) "Added to favorites:" else "Removed from favorites:", onDone) { id ->
            if (current[id] == favorite) Result.Success(true)
            else when (_selectedMenuItem.value) {
                DefaultMenuItem.PASSWORDS -> passwordRepository.favorite(id, appState.userName)
                DefaultMenuItem.CREDIT_CARD -> creditCardRepository.favorite(id, appState.userName)
                DefaultMenuItem.NOTES -> noteRepository.favorite(id, appState.userName)
            }
        }
    }

    fun bulkDelete(onDone: (String) -> Unit) = bulk("Moved to trash:", onDone) { id ->
        when (_selectedMenuItem.value) {
            DefaultMenuItem.PASSWORDS -> passwordRepository.delete(id, appState.userName)
            DefaultMenuItem.CREDIT_CARD -> creditCardRepository.delete(id, appState.userName)
            DefaultMenuItem.NOTES -> noteRepository.delete(id, appState.userName)
        }
    }

    fun bulkRestore(onDone: (String) -> Unit) = bulk("Restored", onDone) { id ->
        when (_selectedMenuItem.value) {
            DefaultMenuItem.PASSWORDS -> passwordRepository.restore(id, appState.userName)
            DefaultMenuItem.CREDIT_CARD -> creditCardRepository.restore(id, appState.userName)
            DefaultMenuItem.NOTES -> noteRepository.restore(id, appState.userName)
        }
    }

    fun bulkPurge(onDone: (String) -> Unit) = bulk("Deleted forever:", onDone) { id ->
        when (_selectedMenuItem.value) {
            DefaultMenuItem.PASSWORDS -> passwordRepository.purge(id)
            DefaultMenuItem.CREDIT_CARD -> creditCardRepository.purge(id)
            DefaultMenuItem.NOTES -> noteRepository.purge(id)
        }
    }

    /** Moves the checked logins into [group] ("Work/Servers"; empty for the top level). */
    fun bulkMoveToGroup(group: String, onDone: (String) -> Unit) {
        val encrypted = vaultMapper.encryptOptional(core.service.Groups.normalize(group)).orEmpty()
        val target = core.service.Groups.normalize(group).ifEmpty { "the top level" }
        bulk("Moved to $target:", onDone) { id -> passwordRepository.organize(id, encrypted, null, appState.userName) }
    }

    /** Adds [tags] (comma-separated) to the checked logins, keeping the tags they already have. */
    fun bulkAddTags(tags: String, onDone: (String) -> Unit) {
        val added = core.service.Tags.parse(tags)
        if (added.isEmpty()) return
        val current = allEntries.associate { it.id to it.tags }
        bulk("Tagged", onDone) { id ->
            val merged = core.service.Tags.parse(core.service.Tags.format(current[id].orEmpty() + added))
            passwordRepository.organize(id, null, vaultMapper.encryptOptional(core.service.Tags.format(merged)).orEmpty(), appState.userName)
        }
    }

    /** Removes [tag] from the checked logins. */
    fun bulkRemoveTag(tag: String, onDone: (String) -> Unit) {
        val current = allEntries.associate { it.id to it.tags }
        bulk("Removed #$tag from", onDone) { id ->
            val remaining = current[id].orEmpty().filterNot { it.equals(tag, ignoreCase = true) }
            passwordRepository.organize(id, null, vaultMapper.encryptOptional(core.service.Tags.format(remaining)).orEmpty(), appState.userName)
        }
    }

    /** Tags used by the checked logins, for "Remove tag". */
    fun checkedTags(): List<String> = allEntries.filter { it.id in _checked.value }
        .flatMap { it.tags }.distinctBy { it.lowercase() }.sortedWith(String.CASE_INSENSITIVE_ORDER)

    fun signOut() {
        clearVault()
        authenticationManager.logout()
    }

    /** True if unlocking also needs a key file. */
    fun keyFileRequired(): Boolean = authenticationManager.keyFileRequired()

    /** YubiKey slot needed to unlock, or null. */
    fun yubiKeySlot(): Int? = authenticationManager.yubiKeySlot()

    suspend fun setMasterPassword(masterPassword: String, keyFile: java.io.File? = null): Result<Boolean> {
        val contents = try {
            keyFile?.let {
                require(it.isFile) { "Key file not found: ${it.absolutePath}" }
                require(it.length() in 1..(10L * 1024 * 1024)) { "A key file must be between 1 byte and 10 MB." }
                it.readBytes()
            }
        } catch (e: Exception) {
            return Result.Error(e.message ?: "Could not read the key file.")
        }
        return authenticationManager.setMasterPassword(masterPassword, contents).also { contents?.fill(0) }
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
        val group = _selectedGroup.value
        val tag = _selectedTag.value
        _entries.value = allEntries
            .filter { !_favoritesOnly.value || it.favorite }
            .filter { group == null || core.service.Groups.isWithin(it.group, group) }
            .filter { tag == null || it.tags.any { t -> t.equals(tag, ignoreCase = true) } }
            .filter {
                query.isEmpty() || it.title.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true) ||
                        it.group.contains(query, ignoreCase = true) || it.tags.any { t -> t.contains(query, ignoreCase = true) }
            }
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
