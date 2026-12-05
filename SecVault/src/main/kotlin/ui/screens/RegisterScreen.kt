package ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.koinScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import com.dokar.sonner.ToastType
import com.dokar.sonner.Toaster
import com.dokar.sonner.rememberToasterState
import core.models.UiState
import ui.components.RegisterScreenContent
import viewmodel.RegisterScreenModel
import kotlin.time.Duration

class RegisterScreen : Screen {

    @Composable
    override fun Content() {

        val navigator = LocalNavigator.current
        val screenModel = koinScreenModel<RegisterScreenModel>()
        val registerState by screenModel.registerState.collectAsState()
        val toasterState = rememberToasterState()

        Toaster(
            state = toasterState,
            alignment = Alignment.TopEnd,
            darkTheme = true,
            showCloseButton = true,
            richColors = true
        )

        RegisterScreenContent(screenModel, navigator, registerState)

        when (val state = registerState) {
            is UiState.Loading -> {} // The Create button shows progress.
            is UiState.Success -> {
                LaunchedEffect(state) {
                    screenModel.clearError()
                    navigator?.replaceAll(LoginScreen("Registered. Sign in with your ${core.platform.Platform.name} password."))
                }
            }

            is UiState.Error -> {
                LaunchedEffect(toasterState) {
                    toasterState.show(
                        message = state.message,
                        type = ToastType.Error,
                        duration = Duration.INFINITE
                    )
                    screenModel.clearError()
                }
            }

            is UiState.Idle -> {}
        }

    }

}