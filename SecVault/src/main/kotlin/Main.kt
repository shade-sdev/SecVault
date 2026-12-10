import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.awt.SwingWindow
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import core.AppState
import core.UpdaterBootstrap
import core.autotype.AutoTypeService
import core.windows.WindowsBackdrop
import di.appModule
import di.repositoryModule
import di.viewModelModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext.startKoin
import org.slf4j.LoggerFactory
import ui.App
import ui.components.design.AppShortcuts
import ui.components.design.Shortcut
import ui.components.design.WindowControls
import ui.screens.LaunchScreen
import ui.theme.SvBrushes
import ui.theme.SvEasing
import ui.theme.svDuration
import java.awt.Dimension
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.lang.management.ManagementFactory
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import javax.imageio.ImageIO
import javax.swing.WindowConstants

/**
 * Main entry point of the application.
 * Initializes Koin for dependency injection and sets up the main application window.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    // The backdrop needs a rendering surface whose alpha Windows' compositor respects. Compose's default on
    // Windows (Direct3D) composites as opaque, so use OpenGL when the backdrop is available.
    if (WindowsBackdrop.isMicaSupported && System.getProperty("skiko.renderApi") == null) {
        System.setProperty("skiko.renderApi", "OPENGL")
    }

    // A release may ship a new updater under a staging name; put it in place.
    UpdaterBootstrap.installUpdaterAsync()

    // Opening the database (Flyway, Hikari) and the services takes about as long as starting the window and the
    // renderer, so do both at once: the window appears straight away and plays the intro while the vault opens.
    val boot = CompletableFuture<Services>()
    Thread({
        try {
            boot.complete(startServices())
        } catch (e: Throwable) {
            boot.completeExceptionally(e)
        }
    }, "startup").apply { isDaemon = true }.start()

    application {
        var mica by remember { mutableStateOf(false) }
        var services by remember { mutableStateOf(boot.getNow(null)) }
        var bootError by remember { mutableStateOf<Throwable?>(null) }
        // The intro plays once per launch (skippable); the app appears when it's done and the vault is ready.
        var introDone by remember { mutableStateOf(!ui.theme.SvMotionSettings.enabled) }
        LaunchedEffect(Unit) {
            if (services != null) return@LaunchedEffect
            runCatching { withContext(Dispatchers.IO) { boot.get() } }
                .onSuccess { services = it }
                .onFailure { bootError = (it as? ExecutionException)?.cause ?: it }
        }
        var composeWindow by remember { mutableStateOf<ComposeWindow?>(null) }
        var lastPlacement by remember { mutableStateOf(WindowPlacement.Floating) }

        fun toggleFullscreen() {
            val window = composeWindow ?: return
            if (window.placement == WindowPlacement.Fullscreen) {
                window.placement = lastPlacement
            } else {
                lastPlacement = window.placement
                window.placement = WindowPlacement.Fullscreen
            }
        }
        WindowControls.toggleFullscreen = ::toggleFullscreen
        WindowControls.minimize = { composeWindow?.isMinimized = true }
        WindowControls.bringToFront = {
            composeWindow?.let {
                it.isMinimized = false
                it.toFront()
                it.requestFocus()
            }
        }

        // A native window built by hand, so the backdrop transparency can be prepared before it is shown.
        // Windows handles dragging, snapping, resizing and maximizing.
        SwingWindow(
            onPreviewKeyEvent = onKey@{ event ->
                if (!introDone) {
                    if (event.type == KeyEventType.KeyDown) introDone = true
                    return@onKey true
                }
                val appState = services?.appState ?: return@onKey false
                appState.recordActivity()
                if (event.type != KeyEventType.KeyDown) return@onKey false
                if (event.key == Key.F11) {
                    toggleFullscreen(); return@onKey true
                }
                if (!event.isCtrlPressed) return@onKey false
                when (event.key) {
                    Key.L -> { appState.clearMasterPassword(); true }
                    Key.F -> { AppShortcuts.emit(Shortcut.Search); true }
                    Key.N -> { AppShortcuts.emit(Shortcut.New); true }
                    Key.S -> { AppShortcuts.emit(Shortcut.Save); true }
                    Key.D -> { AppShortcuts.emit(Shortcut.Clone); true }
                    else -> false
                }
            },
            create = {
                ComposeWindow().apply {
                    title = "SecVault"
                    core.bestEffort { iconImage = ImageIO.read(javaClass.getResource("/assets/icon.png")) }
                    size = Dimension(1240, 780)
                    minimumSize = Dimension(1040, 640)
                    setLocationRelativeTo(null)
                    defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
                    addWindowListener(object : WindowAdapter() {
                        override fun windowClosing(e: WindowEvent) {
                            boot.getNow(null)?.autoType?.stopHotkey()
                            exitApplication()
                        }
                    })
                    WindowsBackdrop.prepareTransparency(this)
                    composeWindow = this
                }
            },
            dispose = { it.dispose() }
        ) {
            LaunchedEffect(Unit) {
                mica = WindowsBackdrop.applyMica(window)
                LoggerFactory.getLogger("Startup").info(
                    "Window shown {} ms after the JVM started.",
                    System.currentTimeMillis() - ManagementFactory.getRuntimeMXBean().startTime
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Over the backdrop, a translucent tint keeps the app's colors while the blur shows through.
                    .background(if (mica) SvBrushes.windowOverMica else SvBrushes.window)
                    .onPointerEvent(PointerEventType.Move) { services?.appState?.recordActivity() }
                    .onPointerEvent(PointerEventType.Press) { services?.appState?.recordActivity() }
                    .onPointerEvent(PointerEventType.Scroll) { services?.appState?.recordActivity() }
            ) {
                ui.components.WindowBackground()
                // The intro plays while the database opens, then fades into the app.
                AnimatedContent(
                    targetState = services != null && introDone,
                    transitionSpec = {
                        (fadeIn(tween(svDuration(320), easing = SvEasing.Decelerate)) +
                                scaleIn(tween(svDuration(420), easing = SvEasing.Emphasized), initialScale = 0.985f)) togetherWith
                                fadeOut(tween(svDuration(200), easing = SvEasing.Accelerate))
                    },
                    label = "launch"
                ) { ready ->
                    if (ready) App() else LaunchScreen(bootError, onFinished = { introDone = true }, onQuit = ::exitApplication)
                }
            }
        }
    }
}

/** What the window needs from the services started in the background. */
private class Services(val appState: AppState, val autoType: AutoTypeService)

/** Koin, the database (with migrations), the Auto-Type hotkey and the SSH agent hooks. Runs off the UI thread. */
private fun startServices(): Services {
    val started = System.nanoTime()
    val koin = startKoin {
        modules(appModule, repositoryModule, viewModelModule)
    }.koin
    val appState = koin.get<AppState>()
    val autoType = koin.get<AutoTypeService>()
    autoType.startHotkey()

    // SSH agent integration: add keys after unlocking, remove them when the vault locks or the app exits.
    val sshAgent = koin.get<core.ssh.SshAgentService>()
    appState.addLockListener { unlocked ->
        Thread({
            if (unlocked) kotlinx.coroutines.runBlocking { sshAgent.addKeysOnUnlock() } else sshAgent.removeKeysOnLock()
        }, "ssh-agent").apply { isDaemon = true }.start()
    }
    Runtime.getRuntime().addShutdownHook(Thread { sshAgent.removeKeysOnLock() })
    LoggerFactory.getLogger("Startup").info(
        "Services ready in {} ms ({} ms after the JVM started).",
        (System.nanoTime() - started) / 1_000_000,
        System.currentTimeMillis() - ManagementFactory.getRuntimeMXBean().startTime
    )
    return Services(appState, autoType)
}
