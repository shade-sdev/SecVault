package core.autotype

import core.AppState
import core.models.Result
import core.models.view.PasswordView
import core.security.SecurityContext
import core.service.VaultMapper
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import repository.password.PasswordRepository

/**
 * Auto-Type: types a login's username/password (or any custom sequence) into another app's window.
 *
 * - Global hotkey (Ctrl+Alt+A): reads the focused window's title, finds matching logins and types the only
 *   match right away; with several or no matches it asks the UI for a choice ([requests]).
 * - From the app: [typeIntoPreviousWindow] hides SecVault, so the previous window gets focus, then types.
 */
class AutoTypeService(
    private val passwordRepository: PasswordRepository,
    private val vaultMapper: VaultMapper,
    private val appState: AppState,
    private val desktop: Desktop? = if (isWindowsOs) WindowsDesktop() else null,
    private val typer: Typer? = if (isWindowsOs) WindowsTyper() else null,
) {
    private val logger = LoggerFactory.getLogger(AutoTypeService::class.java)

    sealed class Request {
        /** Ask the user which login to type into [target]. */
        data class Choose(val target: TargetWindow, val matches: List<PasswordView>, val all: List<PasswordView>) : Request()
        /** The hotkey was pressed while the vault is locked or nobody is signed in. */
        data object Unlock : Request()
        data class Message(val text: String) : Request()
    }

    private val _requests = MutableSharedFlow<Request>(extraBufferCapacity = 4)
    val requests: SharedFlow<Request> = _requests

    private var hotkey: GlobalHotkey? = null

    val isAvailable: Boolean get() = desktop != null && typer != null
    val isHotkeyRegistered: Boolean get() = hotkey?.registered == true

    fun startHotkey() {
        if (!isAvailable || hotkey != null) return
        hotkey = GlobalHotkey(GlobalHotkey.MOD_CONTROL or GlobalHotkey.MOD_ALT, 'A'.code, ::onHotkey).also { it.start() }
    }

    fun stopHotkey() {
        hotkey?.stop()
        hotkey = null
    }

    /** Runs on the hotkey thread. */
    fun onHotkey() {
        val target = desktop?.foreground() ?: return
        if (target.title == "SecVault") {
            _requests.tryEmit(Request.Message("Switch to the app or website you want to sign in to, then press Ctrl+Alt+A."))
            return
        }
        if (SecurityContext.getUserId == null || !appState.isMasterPasswordPresent()) {
            _requests.tryEmit(Request.Unlock)
            return
        }

        val all = loadLogins()
        val matches = AutoTypeMatcher.match(target.title, all)
        if (matches.size == 1) {
            perform(target, matches.single())
        } else {
            _requests.tryEmit(Request.Choose(target, matches, all))
        }
    }

    /** Activates [target] and types [entry]'s sequence into it. */
    fun perform(target: TargetWindow, entry: PasswordView): kotlin.Result<Unit> = runCatching {
        val desktop = desktop ?: error("Auto-Type is only available on Windows.")
        desktop.activate(target)
        Thread.sleep(250)
        desktop.waitForModifiersReleased()
        execute(entry)
    }.onFailure { logger.error("Auto-Type failed: ${it.message}") }

    /**
     * From inside SecVault: [hideSelf] minimizes the window so the previously used window gets focus, then types.
     */
    fun typeIntoPreviousWindow(entry: PasswordView, hideSelf: () -> Unit): kotlin.Result<Unit> = runCatching {
        val desktop = desktop ?: error("Auto-Type is only available on Windows.")
        hideSelf()
        Thread.sleep(500)
        desktop.waitForModifiersReleased()
        val target = desktop.foreground()
        require(target != null && target.title != "SecVault") { "No other window to type into." }
        execute(entry)
    }.onFailure { logger.error("Auto-Type failed: ${it.message}") }

    /** Types the steps of [entry]'s sequence with [typer]. */
    fun execute(entry: PasswordView) {
        val typer = typer ?: error("Auto-Type is only available on Windows.")
        val steps = AutoTypeSequence.parse(AutoTypeSequence.sequenceFor(entry)).getOrThrow()
        steps.forEach { step ->
            when (step) {
                is AutoTypeSequence.Step.Text -> typer.type(step.text)
                is AutoTypeSequence.Step.Value -> typer.type(AutoTypeSequence.valueOf(step.field, entry))
                is AutoTypeSequence.Step.Custom -> typer.type(AutoTypeSequence.customValue(step.name, entry))
                is AutoTypeSequence.Step.Press -> repeat(step.times) { typer.press(step.key) }
                is AutoTypeSequence.Step.Delay -> Thread.sleep(step.millis)
            }
        }
    }

    private fun loadLogins(): List<PasswordView> {
        val userId = SecurityContext.getUserId ?: return emptyList()
        return runBlocking {
            when (val result = passwordRepository.findAllByUserId(userId)) {
                is Result.Success -> result.data.map(vaultMapper::toView).filter { it.readable }
                is Result.Error -> emptyList()
            }
        }
    }

}
