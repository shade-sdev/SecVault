package ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.transitions.FadeTransition
import core.AppState
import kotlinx.coroutines.delay
import org.koin.java.KoinJavaComponent.getKoin
import ui.theme.PasswordColors
import ui.theme.SvTypography
import ui.components.secvault.AutoTypePicker

/**
 * Root composable: theme, navigation and the auto-lock timer.
 */
@Composable
fun App() {
    val appState = getKoin().get<AppState>()

    // Auto-lock: wipe the vault key after AppState.AUTO_LOCK_MILLIS without input.
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            appState.lockIfIdle()
        }
    }

    MaterialTheme(colorScheme = PasswordColors, typography = SvTypography) {
        Navigator(appState.initialScreen()) { navigator: Navigator ->
            FadeTransition(navigator)
        }
        AutoTypePicker()
    }
}
