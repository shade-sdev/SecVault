package core

import java.io.File

/**
 * Resolves files relative to the installed application instead of the process working directory,
 * so launching SecVault from a shortcut or another folder still finds its config and database.
 */
object AppPaths {

    /**
     * The folder containing SecVault.exe when running as a packaged app (jpackage sets `jpackage.app-path`),
     * otherwise the working directory (for example when running from Gradle).
     */
    val baseDir: File by lazy {
        System.getProperty("jpackage.app-path")
            ?.let { File(it).absoluteFile.parentFile }
            ?: File("").absoluteFile
    }

    /**
     * Where the database and settings live. On Windows (and in development) that's [baseDir], as before. An
     * installed macOS or Linux app can't write to its own folder (/Applications, /opt), so it uses the user's
     * data folder: ~/Library/Application Support/SecVault or ~/.local/share/SecVault.
     */
    val dataDir: File by lazy {
        val packaged = System.getProperty("jpackage.app-path") != null
        val os = System.getProperty("os.name").orEmpty()
        when {
            !packaged || os.startsWith("Windows") -> baseDir
            os.startsWith("Mac") -> File(System.getProperty("user.home"), "Library/Application Support/SecVault")
            else -> File(
                System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.local/share"),
                "SecVault"
            )
        }.also { it.mkdirs() }
    }

    fun resolve(path: String): File {
        val file = File(path)
        return if (file.isAbsolute) file else File(dataDir, path)
    }

    /**
     * Makes a relative SQLite file path in a JDBC URL absolute against [baseDir].
     */
    fun resolveJdbcUrl(jdbcUrl: String): String {
        val prefix = "jdbc:sqlite:"
        if (!jdbcUrl.startsWith(prefix)) return jdbcUrl

        val path = jdbcUrl.removePrefix(prefix)
        if (path.isBlank() || path.startsWith(":") || path.startsWith("file:")) return jdbcUrl

        val file = resolve(path)
        adoptLegacyDatabase(file, File(path).absoluteFile)
        return prefix + file.path
    }

    /**
     * Versions before 0.6.0 opened the database relative to the working directory, so it may sit somewhere other
     * than next to SecVault.exe. If there is no database at [target] yet, copy the old one there (with its SQLite
     * journal files). The original is left untouched as a backup.
     */
    fun adoptLegacyDatabase(target: File, legacy: File) {
        if (target.exists() || legacy == target.absoluteFile || !legacy.isFile) return
        target.absoluteFile.parentFile?.mkdirs()
        for (suffix in listOf("", "-wal", "-shm", "-journal")) {
            val source = File(legacy.path + suffix)
            if (source.isFile) source.copyTo(File(target.path + suffix), overwrite = false)
        }
    }

}
