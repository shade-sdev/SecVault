package core.service

import core.AppState
import core.models.Result
import core.security.SecurityContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.poi.EncryptedDocumentException
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.Row
import org.apache.poi.ss.usermodel.Sheet
import org.apache.poi.ss.usermodel.WorkbookFactory
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import repository.creditcard.CreditCard
import repository.creditcard.CreditCardTable
import repository.note.Note
import repository.note.NotesTable
import repository.password.Password
import repository.password.PasswordsTable
import repository.user.User
import java.io.ByteArrayInputStream
import java.time.LocalDateTime

/**
 * Imports entries from an Excel file: the import template or a SecVault backup (protected with the master password).
 * Every value is encrypted before it is stored. Entries that already exist in the vault are skipped.
 */
class ExcelImportService(
    private val appState: AppState,
    private val vaultMapper: VaultMapper,
    private val db: Database,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val logger: Logger = LoggerFactory.getLogger(ExcelImportService::class.java)
) {

    data class ImportSummary(val imported: Int, val skippedDuplicates: Int, val skippedInvalid: Int) {
        val message: String
            get() = buildString {
                append("Imported $imported ${if (imported == 1) "entry" else "entries"}")
                if (skippedDuplicates > 0) append(", skipped $skippedDuplicates already in your vault")
                if (skippedInvalid > 0) append(", skipped $skippedInvalid incomplete row(s)")
                append(".")
            }
    }

    private class Counter {
        var imported = 0
        var duplicates = 0
        var invalid = 0
    }

    suspend fun importExcel(excel: ByteArray): Result<ImportSummary> = withContext(dispatcher) {
        val user = SecurityContext.authenticatedUser ?: return@withContext Result.Error("No authenticated user.")
        val masterPassword = appState.fetchMasterPassword()
            ?: return@withContext Result.Error("Master password is not set.")

        try {
            // Opens both plain .xlsx files and backups protected with the master password.
            val workbook = try {
                WorkbookFactory.create(ByteArrayInputStream(excel), String(masterPassword))
            } catch (e: EncryptedDocumentException) {
                return@withContext Result.Error("This file is protected with a different password than your master password.")
            }

            workbook.use {
                val passwordSheet = it.getSheet("Passwords")
                val creditCardSheet = it.getSheet("Credit Cards")
                val noteSheet = it.getSheet("Notes")

                if (passwordSheet == null || creditCardSheet == null) {
                    // Not a SecVault file: maybe a PassWraith export (one sheet: Username, Password, Websitename, URL, Notes).
                    val first = it.getSheetAt(0)
                    val header = first?.getRow(first.firstRowNum)?.let { row -> row.map { cell -> formatter.formatCellValue(cell) } }
                    if (first != null && header != null && PassWraithImport.matches(header)) {
                        val counter = Counter()
                        transaction(db) {
                            val owner = User.findById(user.id.value) ?: throw IllegalStateException("User not found")
                            importPassWraith(first, header, owner, counter)
                        }
                        return@withContext Result.Success(ImportSummary(counter.imported, counter.duplicates, counter.invalid))
                    }
                    return@withContext Result.Error(
                        "This file isn't a SecVault export, the import template or a PassWraith export."
                    )
                }

                val counter = Counter()
                transaction(db) {
                    val owner = User.findById(user.id.value) ?: throw IllegalStateException("User not found")
                    val imported = importPasswords(passwordSheet, owner, counter)
                    it.getSheet("Attachments")?.let { sheet -> importAttachments(sheet, imported) }
                    importCreditCards(creditCardSheet, owner, counter)
                    noteSheet?.let { sheet -> importNotes(sheet, owner, counter) }
                }

                Result.Success(ImportSummary(counter.imported, counter.duplicates, counter.invalid))
            }
        } catch (e: Exception) {
            logger.error(e.message, e)
            Result.Error("Failed to import Excel: ${e.message}")
        } finally {
            masterPassword.fill('\u0000')
        }
    }

    /** @return The logins created, keyed by their ID in the file (for attachments). */
    private fun importPasswords(sheet: Sheet, owner: User, counter: Counter): Map<String, Password> {
        val created = mutableMapOf<String, Password>()
        val header = sheet.header() ?: return created
        val existing = Password.find { PasswordsTable.user eq owner.id }
            .map(vaultMapper::toView)
            .map { key(it.name, it.username, it.email) }
            .toMutableSet()

        sheet.drop(1).forEach { row ->
            val name = row.value(header, "Name")
            val username = row.value(header, "Username")
            val email = row.value(header, "Email")?.lowercase()
            val password = row.value(header, "Password", trim = false)
            if (name.isNullOrBlank() || password.isNullOrEmpty()) {
                if (!row.isBlank()) counter.invalid++
                return@forEach
            }
            if (!existing.add(key(name, username, email))) {
                counter.duplicates++
                return@forEach
            }

            val entry = Password.new {
                this.user = owner
                this.name = vaultMapper.encrypt(name)
                this.username = vaultMapper.encryptOptional(username)
                this.email = vaultMapper.encryptOptional(email)
                this.password = vaultMapper.encrypt(password)
                this.website = vaultMapper.encryptOptional(row.value(header, "Website"))
                this.websiteIcon = vaultMapper.encryptOptional(row.value(header, "Website Icon"))
                this.passwordCategory = vaultMapper.encryptOptional(row.value(header, "Category"))
                this.totp = vaultMapper.encryptOptional(row.value(header, "TOTP"))
                this.autoType = vaultMapper.encryptOptional(row.value(header, "Auto-Type", trim = false))
                this.notes = vaultMapper.encryptOptional(row.value(header, "Notes", trim = false))
                this.expires = vaultMapper.encryptOptional(
                    row.value(header, "Expires")?.takeIf { runCatching { java.time.LocalDate.parse(it) }.isSuccess }
                )
                this.customFields = vaultMapper.encryptOptional(
                    row.value(header, "Custom Fields", trim = false)?.let { CustomFields.toJson(CustomFields.fromJson(it)) }
                )
                this.groupPath = vaultMapper.encryptOptional(row.value(header, "Group")?.let { Groups.normalize(it) })
                this.tags = vaultMapper.encryptOptional(Tags.format(Tags.parse(row.value(header, "Tags"))))
                this.icon = vaultMapper.encryptOptional(row.value(header, "Icon")?.takeIf { core.models.EntryIcon.fromKey(it) != null })
                this.sshAgent = vaultMapper.encryptOptional(CustomFields.sshToJson(CustomFields.sshFromJson(row.value(header, "SSH Agent", trim = false))))
                this.favorite = row.value(header, "Favorite")?.toBoolean() ?: false
                this.deleted = row.value(header, "Deleted")?.toBoolean() ?: false
                stamp(owner)
            }
            row.value(header, "ID")?.let { created[it] = entry }
            counter.imported++
        }
        return created
    }

    /** Logins from a PassWraith export (see [PassWraithImport]). Logins already in the vault are skipped. */
    private fun importPassWraith(sheet: Sheet, header: List<String>, owner: User, counter: Counter) {
        val columns = PassWraithImport.columns(header)
        val existing = Password.find { PasswordsTable.user eq owner.id }
            .map(vaultMapper::toView)
            .map { key(it.name, it.username, it.email) }
            .toMutableSet()

        sheet.filter { it.rowNum > sheet.firstRowNum }.forEach { row ->
            fun text(column: String) = columns[column]?.let { row.getCell(it) }?.let(formatter::formatCellValue).orEmpty()
            val login = PassWraithImport.toLogin(
                PassWraithImport.Row(text("username"), text("password"), text("websitename"), text("url"), text("notes"))
            ) ?: return@forEach
            if (!existing.add(key(login.name, login.username, login.email))) {
                counter.duplicates++
                return@forEach
            }
            Password.new {
                this.user = owner
                this.name = vaultMapper.encrypt(login.name)
                this.username = vaultMapper.encryptOptional(login.username)
                this.email = vaultMapper.encryptOptional(login.email)
                this.password = vaultMapper.encrypt(login.password)
                this.website = vaultMapper.encryptOptional(login.website)
                this.notes = vaultMapper.encryptOptional(login.notes)
                this.passwordCategory = vaultMapper.encryptOptional(login.category?.name)
                this.groupPath = vaultMapper.encryptOptional(login.group)
                this.tags = vaultMapper.encryptOptional(Tags.format(login.tags))
                this.icon = vaultMapper.encryptOptional(login.icon?.key)
                stamp(owner)
            }
            counter.imported++
        }
    }

    /** Puts attachment parts back together for the logins created by this import. */
    private fun importAttachments(sheet: Sheet, logins: Map<String, Password>) {
        val header = sheet.header() ?: return
        data class Part(val loginId: String, val name: String, val index: Int, val data: String)
        val parts = sheet.drop(1).mapNotNull { row ->
            val loginId = row.value(header, "Password ID") ?: return@mapNotNull null
            val name = row.value(header, "Name", trim = false) ?: return@mapNotNull null
            val index = row.value(header, "Part")?.toDoubleOrNull()?.toInt() ?: 0
            Part(loginId, name, index, row.value(header, "Data", trim = false).orEmpty())
        }
        parts.groupBy { it.loginId to it.name }.forEach { (key, filePart) ->
            val login = logins[key.first] ?: return@forEach
            val bytes = runCatching { java.util.Base64.getDecoder().decode(filePart.sortedBy { it.index }.joinToString("") { it.data }) }
                .getOrNull() ?: return@forEach
            repository.password.PasswordAttachment.new {
                this.password = login
                this.name = vaultMapper.encrypt(key.second)
                this.size = bytes.size.toLong()
                this.data = appState.encryptBytes(bytes)
                this.created = java.time.LocalDateTime.now()
            }
            bytes.fill(0)
        }
    }

    private fun importCreditCards(sheet: Sheet, owner: User, counter: Counter) {
        val header = sheet.header() ?: return
        val existing = CreditCard.find { CreditCardTable.user eq owner.id }
            .map(vaultMapper::toView)
            .map { it.number.filter(Char::isDigit) }
            .toMutableSet()

        sheet.drop(1).forEach { row ->
            val name = row.value(header, "Name")
            val number = row.value(header, "Number")
            val cvc = row.value(header, "CVC")
            val expiryDate = row.value(header, "Expiry Date")
            if (name.isNullOrBlank() || number.isNullOrBlank() || cvc.isNullOrBlank() || expiryDate.isNullOrBlank()) {
                if (!row.isBlank()) counter.invalid++
                return@forEach
            }
            if (!existing.add(number.filter(Char::isDigit))) {
                counter.duplicates++
                return@forEach
            }

            CreditCard.new {
                this.user = owner
                this.owner = owner
                this.name = vaultMapper.encrypt(name)
                this.number = vaultMapper.encrypt(number)
                this.cvc = vaultMapper.encrypt(cvc)
                this.pin = vaultMapper.encryptOptional(row.value(header, "PIN"))
                this.expiryDate = vaultMapper.encrypt(expiryDate)
                this.notes = vaultMapper.encryptOptional(row.value(header, "Notes"))
                this.favorite = row.value(header, "Favorite")?.toBoolean() ?: false
                this.deleted = row.value(header, "Deleted")?.toBoolean() ?: false
                stamp(owner)
            }
            counter.imported++
        }
    }

    private fun importNotes(sheet: Sheet, owner: User, counter: Counter) {
        val header = sheet.header() ?: return
        val existing = Note.find { NotesTable.user eq owner.id }
            .map(vaultMapper::toView)
            .map { it.title + "\u0000" + it.content }
            .toMutableSet()

        sheet.drop(1).forEach { row ->
            val title = row.value(header, "Title")
            val content = row.value(header, "Content", trim = false) ?: ""
            if (title.isNullOrBlank()) {
                if (!row.isBlank()) counter.invalid++
                return@forEach
            }
            if (!existing.add(title + "\u0000" + content)) {
                counter.duplicates++
                return@forEach
            }

            Note.new {
                this.user = owner
                this.title = vaultMapper.encrypt(title)
                this.content = vaultMapper.encrypt(content)
                this.favorite = row.value(header, "Favorite")?.toBoolean() ?: false
                this.deleted = row.value(header, "Deleted")?.toBoolean() ?: false
                stamp(owner)
            }
            counter.imported++
        }
    }

    /** Cell text as Excel shows it, so numeric passwords like 0123 or 1e5 keep their digits. */
    private val formatter = org.apache.poi.ss.usermodel.DataFormatter()

    private fun key(name: String, username: String?, email: String?): String =
        listOf(name, username.orEmpty(), email.orEmpty()).joinToString("\u0000") { it.trim().lowercase() }

    private fun Password.stamp(owner: User) {
        creationDateTime = LocalDateTime.now(); createdBy = owner.userName
        lastUpdateDateTime = LocalDateTime.now(); lastUpdatedBy = owner.userName; version = 1
    }

    private fun CreditCard.stamp(owner: User) {
        creationDateTime = LocalDateTime.now(); createdBy = owner.userName
        lastUpdateDateTime = LocalDateTime.now(); lastUpdatedBy = owner.userName; version = 1
    }

    private fun Note.stamp(owner: User) {
        creationDateTime = LocalDateTime.now(); createdBy = owner.userName
        lastUpdateDateTime = LocalDateTime.now(); lastUpdatedBy = owner.userName; version = 1
    }

    private fun Sheet.header(): List<String>? = getRow(0)?.map { it.stringCellValue.trim() }

    private fun Row.isBlank(): Boolean = all { it.cellType == CellType.BLANK || it.toString().isBlank() }

    /** Reads a cell as text. Secrets and note bodies are read untrimmed so leading/trailing spaces survive. */
    private fun Row.value(header: List<String>, column: String, trim: Boolean = true): String? {
        val index = header.indexOf(column)
        if (index < 0) return null
        val cell = getCell(index) ?: return null

        return when (cell.cellType) {
            CellType.STRING -> (if (trim) cell.stringCellValue.trim() else cell.stringCellValue).takeIf { it.isNotEmpty() }
            CellType.NUMERIC -> cell.numericCellValue.toLong().toString()
            CellType.BOOLEAN -> cell.booleanCellValue.toString()
            else -> null
        }
    }

}
