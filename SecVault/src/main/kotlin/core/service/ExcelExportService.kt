package core.service

import core.AppState
import core.models.Result
import core.models.dto.ExcelExportResult
import core.security.SecurityContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.poi.poifs.crypt.EncryptionInfo
import org.apache.poi.poifs.crypt.EncryptionMode
import org.apache.poi.poifs.filesystem.POIFSFileSystem
import org.apache.poi.ss.usermodel.Sheet
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import repository.creditcard.CreditCard
import repository.creditcard.CreditCardRepository
import repository.note.Note
import repository.note.NoteRepository
import repository.password.Password
import repository.password.PasswordRepository
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.*

/**
 * Exports the vault to a password-protected Excel file (used for Google Drive backups).
 */
class ExcelExportService(
    private val passwordRepository: PasswordRepository,
    private val creditCardRepository: CreditCardRepository,
    private val noteRepository: NoteRepository,
    private val appState: AppState,
    private val vaultMapper: VaultMapper,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    companion object {
        val PASSWORD_HEADER = listOf(
            "Name", "Username", "Email", "Password", "Website", "Website Icon", "Category", "TOTP", "Auto-Type",
            "Notes", "Expires", "Custom Fields", "Favorite", "Deleted",
            "Creation Date", "Created By", "Last Update Date", "Last Updated By", "Version",
            "Group", "Tags", "Icon", "SSH Agent", "ID"
        )
        /** Attachments, split into base64 parts that fit in a cell (Excel allows 32,767 characters). */
        val ATTACHMENT_HEADER = listOf("Password ID", "Name", "Part", "Data")
        const val ATTACHMENT_PART_CHARS = 32_000
        val CREDIT_CARD_HEADER = listOf(
            "Name", "Owner", "Number", "CVC", "PIN", "Expiry Date", "Notes", "Favorite", "Deleted",
            "Creation Date", "Created By", "Last Update Date", "Last Updated By", "Version"
        )
        val NOTE_HEADER = listOf(
            "Title", "Content", "Favorite", "Deleted",
            "Creation Date", "Created By", "Last Update Date", "Last Updated By", "Version"
        )
    }

    /**
     * Exports the vault's current entries (deleted ones are left out) to an .xlsx protected with the master
     * password. The backup file mirrors this; earlier states live in the Drive file's version history.
     */
    suspend fun exportExcel(): Result<ExcelExportResult> = withContext(dispatcher) {
        val userId = SecurityContext.getUserId ?: return@withContext Result.Error("No authenticated user.")
        val masterPassword = appState.fetchMasterPassword()
            ?: return@withContext Result.Error("Master password is not set.")

        try {
            val passwords = when (val r = passwordRepository.findAllByUserId(userId)) {
                is Result.Success -> r.data
                is Result.Error -> return@withContext Result.Error("Error fetching passwords: ${r.message}")
            }
            val cards = when (val r = creditCardRepository.findAllByUserId(userId)) {
                is Result.Success -> r.data
                is Result.Error -> return@withContext Result.Error("Error fetching credit cards: ${r.message}")
            }
            val notes = when (val r = noteRepository.findAllByUserId(userId)) {
                is Result.Success -> r.data
                is Result.Error -> return@withContext Result.Error("Error fetching notes: ${r.message}")
            }

            // Stable order, so an unchanged vault always produces the same rows and fingerprint.
            val passwordRows = passwords.sortedBy { it.id.value }.map(::passwordRow)
            val cardRows = cards.sortedBy { it.id.value }.map(::creditCardRow)
            val noteRows = notes.sortedBy { it.id.value }.map(::noteRow)
            val attachmentRows = passwords.sortedBy { it.id.value }.flatMap { attachmentRows(it) }

            val output = ByteArrayOutputStream()
            XSSFWorkbook().use { workbook ->
                writeSheet(workbook.createSheet("Passwords"), PASSWORD_HEADER, passwordRows)
                writeSheet(workbook.createSheet("Credit Cards"), CREDIT_CARD_HEADER, cardRows)
                writeSheet(workbook.createSheet("Notes"), NOTE_HEADER, noteRows)
                writeSheet(workbook.createSheet("Attachments"), ATTACHMENT_HEADER, attachmentRows, autoSize = false)
                writeEncrypted(workbook, String(masterPassword), output)
            }

            val fingerprint = appState.fingerprint(
                listOf(passwordRows, cardRows, noteRows, attachmentRows).joinToString("\u001E") { rows ->
                    rows.joinToString("\u001D") { it.joinToString("\u001F") }
                }.toByteArray(Charsets.UTF_8)
            )

            val dateTime = SimpleDateFormat("yyyyMMdd_HHmmss").format(Date())
            Result.Success(ExcelExportResult("SecVault_Export_$dateTime.xlsx", output.toByteArray(), fingerprint))
        } catch (e: Exception) {
            Result.Error("Export failed: ${e.message}")
        } finally {
            masterPassword.fill('\u0000')
        }
    }

    private fun passwordRow(password: Password): List<String> {
        val view = vaultMapper.toView(password)
        return listOf(
            view.name, view.username, view.email, view.password, view.website, view.websiteIcon, view.category,
            view.totp, view.autoType,
            view.notes, view.expires?.toString().orEmpty(), CustomFields.toJson(view.customFields).orEmpty(),
            password.favorite.toString(), password.deleted.toString(),
            password.creationDateTime.toString(), password.createdBy,
            password.lastUpdateDateTime.toString(), password.lastUpdatedBy, password.version.toString(),
            view.group, Tags.format(view.tags).orEmpty(), view.icon, CustomFields.sshToJson(view.sshAgent).orEmpty(),
            password.id.value.toString()
        )
    }

    private suspend fun attachmentRows(password: Password): List<List<String>> {
        val attachments = (passwordRepository.findAttachments(password.id.value) as? Result.Success)?.data.orEmpty()
        return attachments.flatMap { attachment ->
            val name = vaultMapper.toView(attachment).name
            val plain = appState.decryptBytes(attachment.data)
            val encoded = Base64.getEncoder().encodeToString(plain)
            plain.fill(0)
            encoded.chunked(ATTACHMENT_PART_CHARS).ifEmpty { listOf("") }.mapIndexed { part, chunk ->
                listOf(password.id.value.toString(), name, part.toString(), chunk)
            }
        }
    }

    private fun creditCardRow(card: CreditCard): List<String> {
        val view = vaultMapper.toView(card)
        return listOf(
            view.name, view.ownerName, view.number, view.cvc, view.pin, view.expiryDate, view.notes,
            card.favorite.toString(), card.deleted.toString(),
            card.creationDateTime.toString(), card.createdBy,
            card.lastUpdateDateTime.toString(), card.lastUpdatedBy, card.version.toString()
        )
    }

    private fun noteRow(note: Note): List<String> {
        val view = vaultMapper.toView(note)
        return listOf(
            view.title, view.content, note.favorite.toString(), note.deleted.toString(),
            note.creationDateTime.toString(), note.createdBy,
            note.lastUpdateDateTime.toString(), note.lastUpdatedBy, note.version.toString()
        )
    }

    private fun writeSheet(sheet: Sheet, header: List<String>, rows: List<List<String>>, autoSize: Boolean = true) {
        sheet.createRow(0).let { row -> header.forEachIndexed { i, name -> row.createCell(i).setCellValue(name) } }
        rows.forEachIndexed { r, values ->
            val row = sheet.createRow(r + 1)
            values.forEachIndexed { c, value -> row.createCell(c).setCellValue(value) }
        }
        if (autoSize) header.indices.forEach { sheet.autoSizeColumn(it) }
    }

    /**
     * Writes the workbook as a password-protected .xlsx (Office agile encryption, AES-256).
     * The file opens in Excel with the master password, and the import screen reads it the same way.
     */
    private fun writeEncrypted(workbook: XSSFWorkbook, password: String, output: OutputStream) {
        POIFSFileSystem().use { fs ->
            val encryptor = EncryptionInfo(EncryptionMode.agile).encryptor
            encryptor.confirmPassword(password)
            encryptor.getDataStream(fs).use { workbook.write(it) }
            fs.writeFilesystem(output)
        }
    }

}
