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
import core.security.SecurityContext
import core.service.ExcelImportService
import core.service.ExcelExportService
import core.security.AuthenticationManager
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

    fun changeMasterPassword(current: String, new: String, confirm: String, onDone: () -> Unit) {
        if (new != confirm) {
            _settingState.value = UiState.Error("The new passwords don't match.")
            return
        }
        screenModelScope.launch(dispatcher) {
            _settingState.value = UiState.Loading
            _settingState.value = when (val result = authenticationManager.changeMasterPassword(current, new)) {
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
            when (val result = googleDriveConfigRepository.updateShareEmail(SecurityContext.getUserId!!, email)) {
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