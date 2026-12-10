package ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.koinScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import com.dokar.sonner.TextToastAction
import com.dokar.sonner.ToastType
import com.dokar.sonner.Toaster
import com.dokar.sonner.rememberToasterState
import core.UpdateCheck
import core.models.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ui.components.LoginScreenContent
import viewmodel.LoginScreenModel
import kotlin.time.Duration.Companion.seconds

/**
 * @param message Optional message shown once when the screen opens (for example after registering).
 */
class LoginScreen(private val message: String? = null) : Screen {

    @Composable
    override fun Content() {

        val navigator = LocalNavigator.current
        val screenModel = koinScreenModel<LoginScreenModel>()
        val loginState by screenModel.loginState.collectAsState()
        val toaster = rememberToasterState()

        Toaster(
            state = toaster,
            alignment = Alignment.TopEnd,
            darkTheme = true,
            showCloseButton = true,
            richColors = true
        )

        LoginScreenContent(screenModel, navigator, loginState)

        LaunchedEffect(Unit) {
            message?.let { toaster.show(message = it, type = ToastType.Success, duration = 6.seconds) }
        }

        // Installed copies start SecVault.exe directly, so offer new releases here; the updater installs them.
        LaunchedEffect(Unit) {
            val newer = withContext(Dispatchers.IO) { UpdateCheck.newerVersion() } ?: return@LaunchedEffect
            toaster.show(
                message = "SecVault $newer is available.",
                action = TextToastAction("Update now") { UpdateCheck.installNow() },
                type = ToastType.Info,
                duration = 60.seconds
            )
        }

        when (val state = loginState) {
            is UiState.Loading -> {} // The Unlock button shows progress.
            is UiState.Success -> {
                LaunchedEffect(state) {
                    navigator?.push(LoginSplashScreen())
                }
            }

            is UiState.Error -> {
                LaunchedEffect(toaster) {
                    toaster.show(
                        message = state.message,
                        type = ToastType.Error,
                        duration = 5.seconds
                    )
                    screenModel.clearError()
                }
            }

            is UiState.Idle -> {}
        }

    }
}