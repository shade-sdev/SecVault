package core

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import java.io.File
import java.lang.management.ManagementFactory
import java.util.prefs.Preferences

/**
 * The vault files SecVault knows about. Each vault is its own SQLite database with its own account, master password
 * and key file; one is open at a time. The list is kept per profile (dev and prod), in the user's preferences.
 * Only paths are stored here, never secrets.
 */
object VaultRegistry {

    data class Vault(val name: String, val path: String) {
        val file: File get() = File(path)
    }

    private val mapper = jacksonObjectMapper()
    private val prefs: Preferences by lazy {
        Preferences.userRoot().node("secvault").node("vaults").node(System.getProperty("app.profile", "dev"))
    }

    /** The database the profile configures (dev.db or secvault.db next to the app). */
    private var defaultPath: String? = null

    /**
     * The JDBC URL to open: the current vault, or [configuredJdbcUrl] when none was chosen. The configured database
     * is always in the list, named "My vault".
     */
    fun resolveJdbcUrl(configuredJdbcUrl: String): String {
        val configured = AppPaths.resolveJdbcUrl(configuredJdbcUrl)
        val prefix = "jdbc:sqlite:"
        if (!configured.startsWith(prefix)) return configured
        defaultPath = File(configured.removePrefix(prefix)).absolutePath
        val current = currentPath()
        return if (current != null && current != defaultPath && File(current).absoluteFile.parentFile?.isDirectory == true) prefix + current
        else configured
    }

    fun vaults(): List<Vault> {
        val stored = runCatching { mapper.readValue<List<Vault>>(prefs.get("list", "[]")) }.getOrDefault(emptyList())
        val default = defaultPath?.let { Vault("My vault", it) }
        return (listOfNotNull(default) + stored).distinctBy { File(it.path).absolutePath.lowercase() }
    }

    fun current(): Vault {
        val path = currentPath() ?: defaultPath
        return vaults().firstOrNull { it.path.equals(path, ignoreCase = true) } ?: vaults().firstOrNull() ?: Vault("My vault", path.orEmpty())
    }

    private fun currentPath(): String? = prefs.get("current", null)

    /** Adds a vault to the list (or renames it if it's already there). */
    fun add(name: String, file: File): Vault {
        val vault = Vault(name.trim().ifEmpty { file.nameWithoutExtension }, file.absolutePath)
        val others = storedList().filterNot { it.path.equals(vault.path, ignoreCase = true) }
        save(others + vault)
        return vault
    }

    /** Takes a vault off the list. The file itself is left alone. */
    fun remove(vault: Vault) {
        save(storedList().filterNot { it.path.equals(vault.path, ignoreCase = true) })
        if (currentPath().equals(vault.path, ignoreCase = true)) prefs.remove("current")
        prefs.flush()
    }

    fun setCurrent(vault: Vault) {
        prefs.put("current", vault.file.absolutePath)
        prefs.flush()
    }

    private fun storedList(): List<Vault> =
        runCatching { mapper.readValue<List<Vault>>(prefs.get("list", "[]")) }.getOrDefault(emptyList())

    private fun save(list: List<Vault>) {
        prefs.put("list", mapper.writeValueAsString(list.filterNot { it.path.equals(defaultPath, ignoreCase = true) }))
        prefs.flush()
    }

    /**
     * Starts a new SecVault process and exits this one, so the newly chosen vault is opened. Works both for the
     * installed app (SecVault.exe) and a development run (same JVM options, classpath and main class).
     */
    fun restartApplication() {
        val exe = System.getProperty("jpackage.app-path")
        val command = if (exe != null) {
            listOf(exe)
        } else {
            val java = File(System.getProperty("java.home"), "bin/" + if (File.separatorChar == '\\') "java.exe" else "java").path
            val jvmArgs = ManagementFactory.getRuntimeMXBean().inputArguments.filterNot { it.startsWith("-agentlib") || it.startsWith("-javaagent") }
            listOf(java) + jvmArgs + listOf("-cp", System.getProperty("java.class.path"), "MainKt")
        }
        ProcessBuilder(command).directory(File("").absoluteFile).inheritIO().start()
        kotlin.system.exitProcess(0)
    }
}
