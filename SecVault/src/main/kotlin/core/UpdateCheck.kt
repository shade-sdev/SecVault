package core

import com.fasterxml.jackson.databind.ObjectMapper
import core.platform.Platform
import org.slf4j.LoggerFactory
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlin.system.exitProcess

/**
 * Tells SecVault when a newer release is out, so it can offer to update.
 *
 * Installs from the installer start SecVault.exe directly, not the updater, so the app checks itself. Installing
 * is still the updater's job: it verifies the signed update.json and the download before replacing any file.
 */
object UpdateCheck {

    private val logger = LoggerFactory.getLogger(UpdateCheck::class.java)

    /** The signed update.json attached to the latest release (the same file the updater reads). */
    private const val UPDATE_JSON_URL = "https://github.com/shade-sdev/SecVault/releases/latest/download/update.json"

    /** The updater next to SecVault.exe, when this is an installed Windows build that has one. */
    fun updater(): File? {
        if (!Platform.isWindows || System.getProperty("jpackage.app-path") == null) return null
        return File(AppPaths.baseDir, UpdaterBootstrap.UPDATER).takeIf { it.isFile }
    }

    /** The newer version available, or null when up to date, offline, or updates can't be installed from here. */
    fun newerVersion(current: String = AppVersion.current): String? {
        if (updater() == null || current == "dev") return null
        return try {
            val client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(5))
                .build()
            val request = HttpRequest.newBuilder(URI.create(UPDATE_JSON_URL)).timeout(Duration.ofSeconds(10)).GET().build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() != 200) return null
            val latest = ObjectMapper().readTree(response.body())?.get("Version")?.asText()?.trim().orEmpty()
            latest.takeIf { isNewer(it, current) }
        } catch (e: Exception) {
            logger.info("Update check skipped: {}", e.message)
            null
        }
    }

    /** True if [candidate] is a higher dotted version than [current] ("0.7.10" > "0.7.9"). */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parts(candidate) ?: return false
        val b = parts(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun parts(version: String): List<Int>? =
        version.split('.').map { it.toIntOrNull() ?: return null }.takeIf { it.isNotEmpty() }

    /** Starts the updater, which waits for SecVault to close, installs the release and starts SecVault again. */
    fun installNow() {
        val updater = updater() ?: return
        ProcessBuilder(updater.absolutePath).directory(updater.parentFile).start()
        exitProcess(0)
    }
}
