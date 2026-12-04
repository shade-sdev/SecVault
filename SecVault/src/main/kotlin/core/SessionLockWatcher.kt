package core

import core.windows.WindowsSession

/**
 * Decides when the vault should lock: after the idle timeout, when Windows locks, or after the PC slept.
 *
 * Call [tick] every few seconds. Sleep and hibernation are noticed because the clock jumps between ticks.
 */
class SessionLockWatcher(
    private val appState: AppState,
    private val sessionLocked: () -> Boolean = WindowsSession::isLocked,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleepGapMillis: Long = 60_000
) {
    private var lastTick = clock()

    /** @return Why the vault was locked by this tick, or null if it wasn't. */
    fun tick(): String? {
        val now = clock()
        val gap = now - lastTick
        lastTick = now

        if (!appState.isMasterPasswordPresent()) return null

        val reason = when {
            appState.lockOnSessionLock && gap > sleepGapMillis -> "the PC was asleep"
            appState.lockOnSessionLock && sessionLocked() -> "Windows was locked"
            else -> null
        }
        if (reason != null) {
            appState.clearMasterPassword()
            return reason
        }
        return if (appState.lockIfIdle(now)) "it was idle" else null
    }
}
