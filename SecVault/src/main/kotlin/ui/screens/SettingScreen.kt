package ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.koinScreenModel
import com.dokar.sonner.ToastType
import com.dokar.sonner.Toaster
import com.dokar.sonner.rememberToasterState
import core.models.UiState
import core.models.enumeration.FileExtensions
import ui.components.setting.SettingScreenContent
import viewmodel.SettingScreenModel
import kotlin.time.Duration.Companion.seconds

class SettingScreen : Screen {

    @Composable
    override fun Content() {
        val screenModel = koinScreenModel<SettingScreenModel>()

        val settingState by screenModel.settingState.collectAsState()
        val jsonFileDialogState by screenModel.jsonFileDialogState.collectAsState()
        val excelFileDialogState by screenModel.importExcelFileDialogState.collectAsState()
        val saveExcelFileDialogState by screenModel.saveExcelFileDialogState.collectAsState()
        val toasterState = rememberToasterState()

        // File dialogs. Each flag is reset even when the dialog is cancelled, or it would reopen on recomposition.
        if (jsonFileDialogState) {
            screenModel.showSelectFileDialog(FileExtensions.JSON)?.readBytes()?.let { screenModel.saveConfigFile(it) }
            screenModel.onJsonDialog()
        }
        if (excelFileDialogState) {
            screenModel.showSelectFileDialog(FileExtensions.XLSX)?.readBytes()?.let { screenModel.importPasswords(it) }
            screenModel.onImportExcelDialog()
        }
        if (saveExcelFileDialogState) {
            screenModel.saveTemplateDialog()?.let {
                javaClass.classLoader.getResourceAsStream("assets/SecVault_Import_Template.xlsx")?.readBytes()
                    ?.let { excelFile -> it.writeBytes(excelFile) }
            }
            screenModel.onExportExcelTemplateDialog()
        }

        Box(Modifier.fillMaxSize()) {
            SettingScreenContent(screenModel)
            Toaster(state = toasterState, alignment = Alignment.BottomEnd, darkTheme = true, showCloseButton = true, richColors = true)
        }

        when (val state = settingState) {
            is UiState.Error -> LaunchedEffect(state) {
                toasterState.show(message = state.message, type = ToastType.Error, duration = 6.seconds)
                screenModel.clearError()
            }

            is UiState.Success<*> -> LaunchedEffect(state) {
                toasterState.show(message = state.message ?: "Done", type = ToastType.Success, duration = 4.seconds)
                screenModel.clearError()
            }

            else -> {}
        }
    }

}
