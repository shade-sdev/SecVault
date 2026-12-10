package core

import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Puts the updater next to SecVault.exe, where the update check starts it and where older desktop shortcuts point.
 *
 * The packaged app carries the updater in its resources (`app/resources/SecVaultUpdater.exe`), so both the
 * installer and the update zip contain it once. On start, SecVault copies it over `SecVaultUpdater.exe` when that is
 * missing or different. Releases up to 0.7.5 shipped it instead as `SecVaultUpdater.new.exe` next to SecVault.exe;
 * that file is still moved into place if present.
 *
 * The updater that just installed a release starts SecVault and then exits, so its .exe can be locked for a moment:
 * the copy retries for a while, and otherwise on the next start.
 */
object UpdaterBootstrap {

    private val logger = LoggerFactory.getLogger(UpdaterBootstrap::class.java)

    const val UPDATER = "SecVaultUpdater.exe"
    const val STAGED_UPDATER = "SecVaultUpdater.new.exe"

    /** The updater inside the packaged app's resources, or null when not packaged with one. */
    fun bundledUpdater(): File? =
        System.getProperty("compose.application.resources.dir")?.let { File(it, UPDATER) }?.takeIf { it.isFile }

    /** Starts the install in the background, so it never delays opening the app. Packaged Windows builds only. */
    fun installUpdaterAsync(dir: File = AppPaths.baseDir, bundled: File? = bundledUpdater()) {
        if (System.getProperty("jpackage.app-path") == null) return
        writeAppJson(dir)
        if (bundled == null && !File(dir, STAGED_UPDATER).exists()) return
        Thread({ installUpdater(dir, bundled) }, "secvault-updater-bootstrap").apply { isDaemon = true }.start()
    }

    /**
     * Installs the staged or bundled updater as `SecVaultUpdater.exe` in [dir].
     * @return True if the updater was installed or replaced.
     */
    fun installUpdater(dir: File, bundled: File?, attempts: Int = 30, waitMillis: Long = 1000): Boolean {
        val staged = File(dir, STAGED_UPDATER)
        val target = File(dir, UPDATER)
        val source = when {
            staged.exists() -> staged
            bundled != null && bundled.isFile && !sameContent(bundled, target) -> bundled
            else -> return false
        }

        repeat(attempts) { attempt ->
            try {
                // Installers may mark the updater read-only, and Windows won't replace a read-only file.
                if (target.exists() && !target.canWrite()) target.setWritable(true)
                if (source == staged) {
                    Files.move(staged.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } else {
                    // Copy beside the target, then swap, so a half-written updater is never left in place.
                    val partial = File(dir, "$UPDATER.partial")
                    Files.copy(source.toPath(), partial.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    Files.move(partial.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
                logger.info("Installed the updater.")
                return true
            } catch (e: Exception) {
                // Most likely the old updater is still running and its .exe is locked.
                if (attempt == attempts - 1) logger.warn("Could not install the updater yet: {}", e.message)
                Thread.sleep(waitMillis)
            }
        }
        return false // tried again on the next start
    }

    /**
     * Writes app.json (`{"name": "SecVault", "version": "x.y.z"}`) next to SecVault.exe: the updater reads the
     * installed version from it. The update zip carries one; an install from the installer doesn't.
     */
    fun writeAppJson(dir: File, version: String = AppVersion.current) {
        if (version == "dev") return
        val file = File(dir, "app.json")
        val json = "{\n    \"name\": \"SecVault\",\n    \"version\": \"$version\"\n}\n"
        try {
            if (!file.isFile || !file.readText().contains("\"$version\"")) file.writeText(json)
        } catch (e: Exception) {
            logger.warn("Could not write {}: {}", file, e.message)
        }
    }

    private fun sameContent(a: File, b: File): Boolean {
        if (!b.isFile || a.length() != b.length()) return false
        return sha256(a).contentEquals(sha256(b))
    }

    private fun sha256(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest()
    }
}
