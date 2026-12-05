package viewmodel

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import core.external.google.AuthState
import core.external.google.GoogleAppState
import core.external.google.GoogleAuthManager
import core.job.BackupJob
import core.models.Result
import core.models.UiState
import core.models.dto.GoogleDriveConfigDto
import core.models.enumeration.FileExtensions
import core.security.AuthenticationManager
import core.security.SecurityContext
import core.service.ExcelExportService
import core.service.ExcelImportService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import repository.google.GoogleDriveConfigRepository
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

class SettingScreenModel(
    private val googleDriveConfigRepository: GoogleDriveConfigRepository,
    private val googleAuthManager: GoogleAuthManager,
    private val importExcelImportService: ExcelImportService,
    private val backupJob: BackupJob,
    private val exportService: ExcelExportService,
    private val authenticationManager: AuthenticationManager,
    private val csvService: core.service.CsvService,
    private val appState: core.AppState,
    private val kdbxService: core.service.KdbxService,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) : ScreenModel {

    private val _settingState = MutableStateFlow<UiState<Boolean>>(UiState.Idle)
    val settingState: StateFlow<UiState<Boolean>> = _settingState.asStateFlow()

    private val _jsonFileDialogState = MutableStateFlow(false)
    val jsonFileDialogState: StateFlow<Boolean> = _jsonFileDialogState.asStateFlow()

    private val _importExcelFileDialogState = MutableStateFlow(false)
    val importExcelFileDialogState: StateFlow<Boolean> = _importExcelFileDialogState.asStateFlow()

    private val _saveExcelFileDialogState = MutableStateFlow(false)
    val saveExcelFileDialogState: StateFlow<Boolean> = _saveExcelFileDialogState.asStateFlow()

    private val _shareEmail = MutableStateFlow("")
    val shareEmail: StateFlow<String> = _shareEmail.asStateFlow()

    private val _lastBackup = MutableStateFlow<java.time.LocalDateTime?>(null)
    val lastBackup: StateFlow<java.time.LocalDateTime?> = _lastBackup.asStateFlow()

    private val _shareEmailConfirmed = MutableStateFlow(false)
    val shareEmailConfirmed: StateFlow<Boolean> = _shareEmailConfirmed.asStateFlow()

    private companion object {
        val EMAIL_REGEX = Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""")
    }

    /** How the vault is protected, for the Security section. */
    data class SecurityInfo(
        val kdf: String?,
        val keyFileRequired: Boolean,
        val autoLockMinutes: Int,
        val lockOnSessionLock: Boolean,
        /** YubiKey slot the vault needs, or null. */
        val yubiKeySlot: Int? = null,
        /** Why a YubiKey can't be used on this computer, or null. */
        val yubiKeyUnavailable: String? = null,
    )

    private val _security = MutableStateFlow(readSecurity())
    val security: StateFlow<SecurityInfo> = _security.asStateFlow()

    private fun readSecurity() = SecurityInfo(
        kdf = authenticationManager.kdfDescription(),
        keyFileRequired = authenticationManager.keyFileRequired(),
        autoLockMinutes = (appState.autoLockMillis / 60_000).toInt(),
        lockOnSessionLock = appState.lockOnSessionLock,
        yubiKeySlot = authenticationManager.yubiKeySlot(),
        yubiKeyUnavailable = authenticationManager.yubiKeyUnavailableReason(),
    )

    fun refreshSecurity() {
        _security.value = readSecurity()
    }

    /** Lets the user pick any file (key files can be any file). */
    fun pickAnyFile(title: String): File? {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply { isVisible = true }
        val dir = dialog.directory ?: return null
        val name = dialog.file ?: return null
        return File(dir, name).takeIf { it.isFile }
    }

    /** Asks where to save a file; null if the user cancels. Adds [extension] when missing. */
    fun saveFileDialog(title: String, defaultName: String, extension: String): File? {
        val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE).apply {
            file = defaultName
            isVisible = true
        }
        val dir = dialog.directory ?: return null
        val name = dialog.file ?: return null
        return File(dir, if (name.endsWith(".$extension", ignoreCase = true)) name else "$name.$extension")
    }

    /**
     * Creates a new random key file where the user chooses. It isn't used until it's set with [changeKeyFile].
     */
    fun createKeyFile(): File? {
        val target = saveFileDialog("Create key file", "SecVault.keyx", "keyx") ?: return null
        if (target.exists()) {
            _settingState.value = UiState.Error("${target.name} already exists. Choose a new file name.")
            return null
        }
        return try {
            target.writeBytes(core.security.MasterPasswordManager.generateKeyFile())
            target
        } catch (e: Exception) {
            _settingState.value = UiState.Error("Could not create ${target.name}: ${e.message}")
            null
        }
    }

    /**
     * Sets, replaces or removes the key file. Re-encrypts the vault.
     * @param newKeyFile The key file to require from now on, or null to stop requiring one.
     */
    fun changeKeyFile(currentPassword: String, currentKeyFile: File?, newKeyFile: File?, onDone: () -> Unit) {
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            val change = try {
                if (newKeyFile == null) AuthenticationManager.KeyFileChange.Remove
                else AuthenticationManager.KeyFileChange.Use(readKeyFile(newKeyFile))
            } catch (e: Exception) {
                _settingState.value = UiState.Error(e.message ?: "Could not read the key file.")
                return@launch
            }
            val current = try {
                currentKeyFile?.let(::readKeyFile)
            } catch (e: Exception) {
                _settingState.value = UiState.Error(e.message ?: "Could not read the current key file.")
                return@launch
            }
            _settingState.value = when (val result = authenticationManager.changeCredentials(currentPassword, current, null, change)) {
                is Result.Success -> {
                    onDone()
                    refreshSecurity()
                    UiState.Success(true, result.data)
                }
                is Result.Error -> UiState.Error(result.message)
            }
        }
    }

    /** Requires the YubiKey in [slot] to unlock, or stops requiring it when [slot] is null. */
    fun setYubiKey(currentPassword: String, currentKeyFile: File?, slot: Int?, onDone: () -> Unit) {
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            val current = try {
                currentKeyFile?.let(::readKeyFile)
            } catch (e: Exception) {
                _settingState.value = UiState.Error(e.message ?: "Could not read the current key file.")
                return@launch
            }
            val change = if (slot == null) AuthenticationManager.YubiKeyChange.Remove else AuthenticationManager.YubiKeyChange.Use(slot)
            _settingState.value = when (val result = authenticationManager.changeCredentials(
                currentPassword, current, null, AuthenticationManager.KeyFileChange.Keep, change
            )) {
                is Result.Success -> {
                    onDone()
                    refreshSecurity()
                    UiState.Success(true, result.data)
                }
                is Result.Error -> UiState.Error(result.message)
            }
            current?.fill(0)
        }
    }

    fun setAutoLock(minutes: Int) = saveLockSettings(minutes, _security.value.lockOnSessionLock)

    fun setLockOnSessionLock(enabled: Boolean) = saveLockSettings(_security.value.autoLockMinutes, enabled)

    private fun saveLockSettings(minutes: Int, lockOnSessionLock: Boolean) {
        screenModelScope.launch(dispatcher) {
            when (val result = authenticationManager.updateLockSettings(minutes, lockOnSessionLock)) {
                is Result.Success -> refreshSecurity()
                is Result.Error -> _settingState.value = UiState.Error(result.message)
            }
        }
    }

    /** Imports logins from a CSV file exported by KeePassXC, Bitwarden, a browser or another manager. */
    fun importCsv() {
        val file = pickAnyFile("Import CSV") ?: return
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            val text = try {
                file.readText(Charsets.UTF_8)
            } catch (e: Exception) {
                _settingState.value = UiState.Error("Could not read ${file.name}: ${e.message}")
                return@launch
            }
            _settingState.value = when (val result = csvService.importCsv(text)) {
                is Result.Success -> UiState.Success(true, result.data)
                is Result.Error -> UiState.Error(result.message)
            }
        }
    }

    /** Exports logins as unencrypted CSV in KeePassXC's layout. */
    fun exportCsv() {
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            when (val export = csvService.exportCsv()) {
                is Result.Error -> _settingState.value = UiState.Error(export.message)
                is Result.Success -> {
                    val target = saveFileDialog("Export logins as CSV", "SecVault_Logins.csv", "csv")
                    if (target == null) {
                        _settingState.value = UiState.Idle
                        return@launch
                    }
                    _settingState.value = try {
                        target.writeText(export.data, Charsets.UTF_8)
                        UiState.Success(true, "Exported to ${target.name}. It isn't encrypted: delete it once it's imported.")
                    } catch (e: Exception) {
                        UiState.Error("Could not write ${target.name}: ${e.message}")
                    }
                }
            }
        }
    }

    /** Asks for a .kdbx file to import. */
    fun pickKdbxFile(): File? = pickAnyFile("Import KeePass database (.kdbx)")

    /** Imports a KeePass file opened with [password] and an optional [keyFile]. */
    fun importKdbx(file: File, password: String, keyFile: File?) {
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            val key = try {
                keyFile?.let(::readKeyFile)
            } catch (e: Exception) {
                _settingState.value = UiState.Error(e.message ?: "Could not read the key file.")
                return@launch
            }
            val bytes = try {
                require(file.length() <= 512L * 1024 * 1024) { "${file.name} is too large." }
                file.readBytes()
            } catch (e: Exception) {
                _settingState.value = UiState.Error("Could not read ${file.name}: ${e.message}")
                return@launch
            }
            _settingState.value = when (val result = kdbxService.import(bytes, password, key)) {
                is Result.Success -> UiState.Success(true, result.data)
                is Result.Error -> UiState.Error(result.message)
            }
            key?.fill(0)
        }
    }

    /** Exports the vault as a KeePass KDBX 4 file protected with [password] and an optional [keyFile]. */
    fun exportKdbx(password: String, keyFile: File?) {
        val target = saveFileDialog("Export KeePass database", "SecVault.kdbx", "kdbx") ?: return
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            val key = try {
                keyFile?.let(::readKeyFile)
            } catch (e: Exception) {
                _settingState.value = UiState.Error(e.message ?: "Could not read the key file.")
                return@launch
            }
            _settingState.value = when (val result = kdbxService.export(password, key)) {
                is Result.Error -> UiState.Error(result.message)
                is Result.Success -> try {
                    target.writeBytes(result.data)
                    UiState.Success(true, "Exported to ${target.name}. Open it in KeePassXC with the password you set.")
                } catch (e: Exception) {
                    UiState.Error("Could not write ${target.name}: ${e.message}")
                }
            }
            key?.fill(0)
        }
    }

    private fun readKeyFile(file: File): ByteArray {
        require(file.isFile) { "Key file not found: ${file.name}" }
        require(file.length() in 1..(10L * 1024 * 1024)) { "A key file must be between 1 byte and 10 MB." }
        return file.readBytes()
    }

    private val _googleAppState = MutableStateFlow<GoogleAppState?>(GoogleAppState.getInitialAppState())
    val googleAppState: StateFlow<GoogleAppState?> = _googleAppState.asStateFlow()

    fun onJsonDialog() {
        _jsonFileDialogState.value = !_jsonFileDialogState.value
    }

    fun onImportExcelDialog() {
        _importExcelFileDialogState.value = !_importExcelFileDialogState.value
    }

    fun onExportExcelTemplateDialog() {
        _saveExcelFileDialogState.value = !_saveExcelFileDialogState.value
    }

    fun showSelectFileDialog(extension: FileExtensions): File? {
        val dialog = FileDialog(null as Frame?, "Select a JSON File", FileDialog.LOAD).apply {
            file = extension.filter
            isVisible = true
        }
        dialog.directory?.let { dir ->
            dialog.file?.let { fileName ->
                val selectedFile = File(dir, fileName)
                if (selectedFile.exists() && selectedFile.extension.equals(
                        extension.fileExtension,
                        ignoreCase = true
                    )
                ) {
                    return selectedFile
                }
            }
        }

        return null
    }

    /** Asks where to save the import template; null if the user cancels. */
    fun saveTemplateDialog(): File? = saveDialog("Save Template", "SecVault_Import_Template.xlsx")

    private fun saveDialog(title: String, defaultName: String): File? {
        val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE).apply {
            file = defaultName
            isVisible = true
        }
        val dir = dialog.directory ?: return null
        val name = dialog.file ?: return null
        return File(dir, if (name.endsWith(".xlsx", ignoreCase = true)) name else "$name.xlsx")
    }

    /**
     * Exports the vault to a local .xlsx protected with the master password (same format as backups; it can be
     * imported again or opened in Excel with the master password).
     */
    fun exportVault() {
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            when (val export = exportService.exportExcel()) {
                is Result.Error -> _settingState.value = UiState.Error(export.message)
                is Result.Success -> {
                    val target = saveDialog("Export Vault", export.data.fileName)
                    if (target == null) {
                        _settingState.value = UiState.Idle
                        return@launch
                    }
                    _settingState.value = try {
                        target.writeBytes(export.data.data)
                        UiState.Success(true, "Exported to ${target.name}. Open it with your master password.")
                    } catch (e: Exception) {
                        UiState.Error("Could not write ${target.name}: ${e.message}")
                    }
                }
            }
        }
    }

    fun changeMasterPassword(current: String, new: String, confirm: String, currentKeyFile: File? = null, onDone: () -> Unit) {
        if (new != confirm) {
            _settingState.value = UiState.Error("The new passwords don't match.")
            return
        }
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            val keyFile = try {
                currentKeyFile?.let(::readKeyFile)
            } catch (e: Exception) {
                _settingState.value = UiState.Error(e.message ?: "Could not read the key file.")
                return@launch
            }
            _settingState.value = when (val result = authenticationManager.changeMasterPassword(current, new, keyFile)) {
                is Result.Success -> {
                    onDone()
                    // The next backup re-protects the Drive file with the new master password.
                    backupJob.start()
                    UiState.Success(true, result.data)
                }

                is Result.Error -> UiState.Error(result.message)
            }
        }
    }

    fun saveConfigFile(file: ByteArray) {
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            when (val result =
                googleDriveConfigRepository.save(GoogleDriveConfigDto(SecurityContext.authenticatedUser!!, file))) {
                is Result.Success -> _settingState.value = UiState.Success(result.data, "File successfully saved")
                is Result.Error -> _settingState.value = UiState.Error(result.message)
            }
        }
    }

    fun importPasswords(file: ByteArray) {
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            when (val result =
                importExcelImportService.importExcel(file)) {
                is Result.Success -> _settingState.value = UiState.Success(true, result.data.message)
                is Result.Error -> _settingState.value = UiState.Error(result.message)
            }
        }
    }

    fun resetFolderId() {
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            when (val result =
                googleDriveConfigRepository.resetFolder(SecurityContext.getUserId!!)) {
                is Result.Success -> _settingState.value = UiState.Success(result.data, "Folder reset successful")
                is Result.Error -> _settingState.value = UiState.Error(result.message)
            }
        }
    }

    fun initBackup() {
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            when (val result = backupJob.start()) {
                is Result.Success -> {
                    _settingState.value = UiState.Success(true, result.data)
                    loadShareEmail()
                }
                is Result.Error -> _settingState.value = UiState.Error(result.message)
            }
        }
    }

    fun authenticateGoogleDrive() {
        _googleAppState.value = GoogleAppState.Authenticating()
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            when (val result = googleAuthManager.authenticate()
            ) {
                is AuthState.Authorized -> {
                    _googleAppState.value = GoogleAppState.Authenticated()
                    _settingState.value = UiState.Success(true, "Successfully authenticated")
                }

                is AuthState.Failed -> {
                    _googleAppState.value = GoogleAppState.AuthenticationError(result.error)
                    _settingState.value = UiState.Error(result.error)
                }
            }
        }
    }

    fun clearError() {
        _settingState.value = UiState.Idle
    }

    /**
     * Loads the confirmed backup share email, or suggests the account email if none is confirmed yet.
     */
    fun loadShareEmail() {
        screenModelScope.launch(dispatcher) {
            val userId = SecurityContext.getUserId ?: return@launch
            val config = (googleDriveConfigRepository.findByUserId(userId) as? Result.Success)?.data
            _lastBackup.value = config?.lastBackupDate
            val confirmed = config?.shareEmail
            _shareEmailConfirmed.value = confirmed != null
            _shareEmail.value = confirmed ?: SecurityContext.authenticatedUser?.email.orEmpty()
        }
    }

    fun onShareEmailChange(email: String) {
        _shareEmail.value = email
        _shareEmailConfirmed.value = false
    }

    /**
     * Saves the email the backup folder is shared with. Backups do not run until this is confirmed.
     */
    fun confirmShareEmail() {
        val email = _shareEmail.value.trim()
        if (!EMAIL_REGEX.matches(email)) {
            _settingState.value = UiState.Error("Enter a valid email address.")
            return
        }
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            // Also the account email (shown on the Profile page): they're one address.
            when (val result = core.service.AccountEmail.update(email, shareRequired = true)) {
                is Result.Success -> {
                    _shareEmailConfirmed.value = true
                    _settingState.value = UiState.Success(true, "Backups will be shared with $email")
                }

                is Result.Error -> _settingState.value = UiState.Error(result.message)
            }
        }
    }

    /**
     * Permanently deletes backup folders and files this service account created, except the current folder.
     */
    fun deleteOldBackups() {
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            _settingState.value = when (val result = backupJob.deleteOldBackups()) {
                is Result.Success -> UiState.Success(true, result.data)
                is Result.Error -> UiState.Error(result.message)
            }
        }
    }

}