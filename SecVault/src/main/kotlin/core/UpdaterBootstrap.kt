package core

import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Installs a new updater shipped with a release.
 *
 * Releases contain the updater as `SecVaultUpdater.new.exe`, because an installed updater extracts the release
 * while it is running and cannot overwrite its own `SecVaultUpdater.exe`. When SecVault starts, it moves the new
 * file over `SecVaultUpdater.exe`. The updater that just installed the release launches SecVault and then exits,
 * so the swap retries for a while until the old updater's file is no longer locked.
 */
object UpdaterBootstrap {

    private val logger = LoggerFactory.getLogger(UpdaterBootstrap::class.java)

    const val UPDATER = "SecVaultUpdater.exe"
    const val STAGED_UPDATER = "SecVaultUpdater.new.exe"

    /** Starts the swap in the background, so it never delays opening the app. */
    fun installStagedUpdaterAsync(dir: File = AppPaths.baseDir) {
        if (!File(dir, STAGED_UPDATER).exists()) return
        Thread({ installStagedUpdater(dir) }, "secvault-updater-bootstrap").apply { isDaemon = true }.start()
    }

    /**
     * Moves `SecVaultUpdater.new.exe` over `SecVaultUpdater.exe`.
     * @return True if a staged updater was installed.
     */
    fun installStagedUpdater(dir: File, attempts: Int = 30, waitMillis: Long = 1000): Boolean {
        val staged = File(dir, STAGED_UPDATER)
        if (!staged.exists()) return false
        val target = File(dir, UPDATER)

        repeat(attempts) { attempt ->
            try {
                // Installers may mark the updater read-only, and Windows won't replace a read-only file.
                if (target.exists() && !target.canWrite()) target.setWritable(true)
                Files.move(staged.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                logger.info("Installed the new updater.")
                return true
            } catch (e: Exception) {
                // Most likely the old updater is still running and its .exe is locked.
                if (attempt == attempts - 1) logger.warn("Could not install the new updater yet: {}", e.message)
                Thread.sleep(waitMillis)
            }
        }
        return false // tried again on the next start
    }
}
