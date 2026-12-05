package core.service

import core.AppState
import core.models.Result
import core.models.view.CustomField
import core.models.view.PasswordView
import core.security.SecurityContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import repository.password.Password
import repository.password.PasswordsTable
import repository.user.User
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Moves logins between SecVault and other password managers with CSV files.
 *
 * Export uses KeePassXC's CSV layout (Database → Import → CSV in KeePassXC). Import reads KeePassXC's CSV export
 * and the common layouts of Bitwarden, Chrome/Edge and Firefox, matching columns by name.
 */
object CsvInterop {

    val KEEPASSXC_HEADER = listOf("Group", "Title", "Username", "Password", "URL", "Notes", "TOTP", "Icon", "Last Modified", "Created")

    /** A login read from a CSV file, in plain text. */
    data class ImportedLogin(
        val title: String,
        val username: String,
        val password: String,
        val url: String,
        val notes: String,
        val totp: String,
        val customFields: List<CustomField>,
        /** Group path ("Work/Servers"); empty for the top level. */
        val group: String = "",
        val tags: List<String> = emptyList(),
    )

    /** Column names accepted for each value, lowercase. The first match wins. */
    private val TITLE = listOf("title", "name", "account", "item name")
    private val USERNAME = listOf("username", "login_username", "user name", "login", "user")
    private val PASSWORD = listOf("password", "login_password", "pass")
    private val URL = listOf("url", "login_uri", "website", "web site", "uri")
    private val NOTES = listOf("notes", "note", "comments", "extra")
    private val TOTP = listOf("totp", "login_totp", "otp", "otpauth", "one-time password")
    private val GROUP = listOf("group", "folder", "grouping")
    private val TAGS = listOf("tags", "labels")

    /**
     * Reads logins from CSV text. Rows without a password are skipped, and so are non-login rows from Bitwarden
     * (type other than "login").
     *
     * @throws IllegalArgumentException if there is no header with at least a password column.
     */
    fun parseLogins(text: String): List<ImportedLogin> {
        val rows = parse(text).filter { row -> row.any { it.isNotBlank() } }
        require(rows.isNotEmpty()) { "The file is empty." }
        val header = rows.first().map { it.trim().lowercase() }

        fun column(names: List<String>) = names.firstNotNullOfOrNull { name -> header.indexOf(name).takeIf { it >= 0 } }
        val password = column(PASSWORD) ?: throw IllegalArgumentException("No Password column found. Export a CSV with a header row.")
        val title = column(TITLE)
        val username = column(USERNAME)
        val url = column(URL)
        val notes = column(NOTES)
        val totp = column(TOTP)
        val group = column(GROUP)
        val tags = column(TAGS)
        val type = header.indexOf("type").takeIf { it >= 0 }

        return rows.drop(1).mapNotNull { row ->
            fun cell(index: Int?) = index?.let { row.getOrNull(it) }.orEmpty()
            if (type != null && cell(type).isNotBlank() && !cell(type).equals("login", ignoreCase = true)) return@mapNotNull null
            val secret = cell(password)
            if (secret.isEmpty()) return@mapNotNull null

            val site = cell(url).trim()
            val name = cell(title).trim().ifEmpty { hostOf(site) }.ifEmpty { cell(username).trim() }.ifEmpty { "Imported login" }
            val folder = Groups.normalize(cell(group).trim().let { if (it == "Root" || it.startsWith("Root/")) it.removePrefix("Root") else it })
            ImportedLogin(
                title = name,
                username = cell(username).trim(),
                password = secret,
                url = site,
                notes = cell(notes),
                totp = cell(totp).trim(),
                customFields = emptyList(),
                group = folder,
                tags = Tags.parse(cell(tags))
            )
        }
    }

    /** CSV text in KeePassXC's layout. Groups are SecVault's categories (Root when none). */
    fun toKeePassXcCsv(entries: List<PasswordView>): String {
        val stamp = DateTimeFormatter.ISO_LOCAL_DATE_TIME
        val rows = entries.map { e ->
            val notes = buildString {
                append(e.notes)
                if (e.email.isNotBlank() && e.email != e.username) {
                    if (isNotEmpty()) append("\n")
                    append("Email: ${e.email}")
                }
                e.customFields.forEach {
                    if (isNotEmpty()) append("\n")
                    append("${it.name}: ${it.value}")
                }
            }
            val category = e.category.split(",").map { it.trim() }.firstOrNull { it.isNotEmpty() }
            val group = e.group.ifBlank { category?.lowercase()?.replaceFirstChar { it.uppercase() }.orEmpty() }
            listOf(
                if (group.isEmpty()) "Root" else "Root/$group",
                e.name, e.username.ifBlank { e.email }, e.password, e.website, notes, e.totp, "0",
                e.updated.format(stamp), e.created.format(stamp)
            )
        }
        return write(listOf(KEEPASSXC_HEADER) + rows)
    }

    /** RFC 4180 CSV: quoted fields, doubled quotes, line breaks inside quotes. Accepts a UTF-8 BOM. */
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = if (text.startsWith("﻿")) 1 else 0

        fun endField() { row += field.toString(); field.clear() }
        fun endRow() { endField(); rows += row; row = mutableListOf() }

        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                quoted -> field.append(c)
                c == '"' -> quoted = true
                c == ',' -> endField()
                c == '\r' && text.getOrNull(i + 1) == '\n' -> { endRow(); i++ }
                c == '\n' || c == '\r' -> endRow()
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    fun write(rows: List<List<String>>): String = rows.joinToString("\r\n", postfix = "\r\n") { row ->
        row.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" }
    }

    private fun hostOf(url: String): String =
        runCatching { java.net.URI(if ("://" in url) url else "https://$url").host.orEmpty().removePrefix("www.") }.getOrDefault("")
}

/**
 * Imports and exports logins as CSV (see [CsvInterop]).
 */
class CsvService(
    private val appState: AppState,
    private val vaultMapper: VaultMapper,
    private val db: Database,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val logger: Logger = LoggerFactory.getLogger(CsvService::class.java)
) {

    /** Imports logins from CSV text; logins already in the vault (same title and username) are skipped. */
    suspend fun importCsv(text: String): Result<String> = withContext(dispatcher) {
        val user = SecurityContext.authenticatedUser ?: return@withContext Result.Error("No authenticated user.")
        if (!appState.isMasterPasswordPresent()) return@withContext Result.Error("The vault is locked.")

        val logins = try {
            CsvInterop.parseLogins(text)
        } catch (e: IllegalArgumentException) {
            return@withContext Result.Error(e.message ?: "Unreadable CSV file.")
        }

        try {
            var imported = 0
            var duplicates = 0
            transaction(db) {
                val owner = User.findById(user.id.value) ?: throw IllegalStateException("User not found")
                val existing = Password.find { (PasswordsTable.user eq owner.id) and (PasswordsTable.deleted eq false) }
                    .map(vaultMapper::toView)
                    .map { key(it.name, it.username.ifBlank { it.email }) }
                    .toMutableSet()

                logins.forEach { login ->
                    if (!existing.add(key(login.title, login.username))) {
                        duplicates++
                        return@forEach
                    }
                    val isEmail = '@' in login.username && ' ' !in login.username
                    Password.new {
                        this.user = owner
                        this.name = vaultMapper.encrypt(login.title)
                        this.username = vaultMapper.encryptOptional(login.username.takeUnless { isEmail })
                        this.email = vaultMapper.encryptOptional(login.username.lowercase().takeIf { isEmail })
                        this.password = vaultMapper.encrypt(login.password)
                        this.website = vaultMapper.encryptOptional(login.url)
                        this.notes = vaultMapper.encryptOptional(login.notes)
                        this.totp = vaultMapper.encryptOptional(login.totp.takeIf { core.security.Totp.parse(it) != null })
                        this.customFields = vaultMapper.encryptOptional(CustomFields.toJson(login.customFields))
                        this.groupPath = vaultMapper.encryptOptional(login.group)
                        this.tags = vaultMapper.encryptOptional(Tags.format(login.tags))
                        creationDateTime = LocalDateTime.now(); createdBy = owner.userName
                        lastUpdateDateTime = LocalDateTime.now(); lastUpdatedBy = owner.userName; version = 1
                    }
                    imported++
                }
            }
            Result.Success(buildString {
                append("Imported $imported login${if (imported == 1) "" else "s"}")
                if (duplicates > 0) append(", skipped $duplicates already in your vault")
                append(".")
            })
        } catch (e: Exception) {
            logger.error(e.message, e)
            Result.Error("Import failed: ${e.message}")
        }
    }

    /** All live logins as KeePassXC CSV. The result is unencrypted. */
    suspend fun exportCsv(): Result<String> = withContext(dispatcher) {
        val userId = SecurityContext.getUserId ?: return@withContext Result.Error("No authenticated user.")
        if (!appState.isMasterPasswordPresent()) return@withContext Result.Error("The vault is locked.")
        try {
            val views = transaction(db) {
                Password.find { (PasswordsTable.user eq userId) and (PasswordsTable.deleted eq false) }
                    .map(vaultMapper::toView)
                    .filter { it.readable }
                    .sortedBy { it.name.lowercase() }
            }
            Result.Success(CsvInterop.toKeePassXcCsv(views))
        } catch (e: Exception) {
            logger.error(e.message, e)
            Result.Error("Export failed: ${e.message}")
        }
    }

    private fun key(name: String, username: String): String = "${name.trim().lowercase()}\u0000${username.trim().lowercase()}"
}
