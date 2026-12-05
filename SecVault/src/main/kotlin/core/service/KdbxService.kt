package core.service

import app.keemobile.kotpass.constants.BasicField
import app.keemobile.kotpass.constants.PredefinedIcon
import app.keemobile.kotpass.cryptography.EncryptedValue
import app.keemobile.kotpass.database.Credentials
import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.decode
import app.keemobile.kotpass.database.encode
import app.keemobile.kotpass.database.header.KdfParameters
import app.keemobile.kotpass.database.modifiers.binaries
import app.keemobile.kotpass.database.modifiers.modifyBinaries
import app.keemobile.kotpass.models.*
import core.AppState
import core.models.EntryIcon
import core.models.PasswordCategory
import core.models.Result
import core.models.view.CreditCardView
import core.models.view.CustomField
import core.models.view.NoteView
import core.models.view.PasswordView
import core.security.SecurityContext
import core.security.Totp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.LoggerFactory
import repository.creditcard.CreditCard
import repository.creditcard.CreditCardTable
import repository.note.Note
import repository.note.NotesTable
import repository.password.Password
import repository.password.PasswordAttachment
import repository.password.PasswordAttachmentsTable
import repository.password.PasswordsTable
import repository.user.User
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.*

/**
 * Converts between SecVault's content and KeePass KDBX 4 files (the format KeePassXC, KeePass and KeeWeb use).
 *
 * Logins keep their group, tags, icon, TOTP (KeePassXC's "otp" attribute), custom fields, expiry, Auto-Type
 * sequence and attachments. Cards and private notes become entries marked with SecVault custom data, so they come
 * back as cards and notes when the file is imported into SecVault; other apps show them as normal entries.
 */
object KdbxMapping {

    const val TYPE_KEY = "SecVault.Type"
    private const val FAVORITE_KEY = "SecVault.Favorite"
    private const val CATEGORIES_KEY = "SecVault.Categories"
    private const val SSH_KEY = "SecVault.SshAgent"
    private const val WEBSITE_ICON_KEY = "SecVault.WebsiteIcon"
    private const val EMAIL_FIELD = "Email"
    private const val OTP_FIELD = "otp"

    private val CARD_FIELDS = listOf("Card Number", "CVC", "PIN", "Expiry Date", "Card Owner")
    private val RESERVED = BasicField.keys + setOf(OTP_FIELD, "TOTP Seed", "TOTP Settings", "TimeOtp-Secret-Base32",
        "TimeOtp-Secret", "TimeOtp-Secret-Hex", "TimeOtp-Length", "TimeOtp-Period", "TimeOtp-Algorithm")

    /** A login with the plain contents of its attachments. */
    data class Login(val view: PasswordView, val attachments: List<Pair<String, ByteArray>> = emptyList())

    data class Content(
        val logins: List<Login> = emptyList(),
        val cards: List<CreditCardView> = emptyList(),
        val notes: List<NoteView> = emptyList(),
    )

    fun credentials(password: String, keyFile: ByteArray?): Credentials {
        val passphrase = EncryptedValue.fromString(password)
        // KeePass reads a 64-byte key file as hex only when it is valid hex, and hashes it otherwise. kotpass assumes
        // hex, so hash binary 64-byte files here (a 32-byte value is used as the key directly, like KeePass's hash).
        val keyData = keyFile?.let { data ->
            val isHex = data.all { it.toInt().toChar() in '0'..'9' || it.toInt().toChar().lowercaseChar() in 'a'..'f' }
            if (data.size == 64 && !isHex) java.security.MessageDigest.getInstance("SHA-256").digest(data) else data
        }
        return when {
            keyData != null && password.isNotEmpty() -> Credentials.from(passphrase, keyData)
            keyData != null -> Credentials.from(keyData)
            else -> Credentials.from(passphrase)
        }
    }

    // ---------------------------------------------------------------- export

    fun build(content: Content, credentials: Credentials, rootName: String = "SecVault"): KeePassDatabase {
        val base = KeePassDatabase.Ver4x.create(rootName, Meta(generator = "SecVault", name = rootName), credentials)
        val header = base.header.copy(
            kdfParameters = (base.header.kdfParameters as KdfParameters.Argon2).copy(
                variant = KdfParameters.Argon2.Variant.Argon2id,
                memory = 64UL * 1024UL * 1024UL,
                iterations = 4UL,
                parallelism = 2U,
            )
        )

        val binaries = linkedMapOf<okio.ByteString, BinaryData>()
        val tree = Node(rootName)
        content.logins.forEach { login ->
            val references = login.attachments.map { (name, bytes) ->
                val data = BinaryData.Uncompressed(memoryProtection = false, rawContent = bytes).toCompressed()
                binaries[data.hash] = data
                BinaryReference(data.hash, name)
            }
            tree.child(Groups.normalize(login.view.group)).entries += loginEntry(login.view, references)
        }
        if (content.cards.isNotEmpty()) tree.child("Credit Cards").entries += content.cards.map(::cardEntry)
        if (content.notes.isNotEmpty()) tree.child("Private Notes").entries += content.notes.map(::noteEntry)

        val root = tree.toGroup(base.content.group.uuid).copy(
            enableAutoType = base.content.group.enableAutoType,
            enableSearching = base.content.group.enableSearching
        )
        val db = base.copy(header = header, content = base.content.copy(group = root))
        return db.modifyBinaries { it + binaries }
    }

    /** Mutable group tree used while building the export. */
    private class Node(val name: String) {
        val children = linkedMapOf<String, Node>()
        val entries = mutableListOf<Entry>()

        fun child(path: String): Node {
            if (path.isEmpty()) return this
            var node = this
            path.split('/').forEach { part -> node = node.children.getOrPut(part.lowercase()) { Node(part) } }
            return node
        }

        fun toGroup(uuid: UUID = UUID.randomUUID()): Group = Group(
            uuid = uuid,
            name = name,
            icon = PredefinedIcon.Folder,
            groups = children.values.map { it.toGroup() },
            entries = entries.toList()
        )
    }

    private fun instant(time: LocalDateTime): Instant = time.atZone(ZoneId.systemDefault()).toInstant()

    private fun times(created: LocalDateTime, updated: LocalDateTime, expires: java.time.LocalDate? = null) = TimeData(
        creationTime = instant(created),
        lastAccessTime = instant(updated),
        lastModificationTime = instant(updated),
        locationChanged = instant(created),
        expiryTime = expires?.atStartOfDay(ZoneId.systemDefault())?.toInstant(),
        expires = expires != null,
    )

    private fun plain(value: String) = EntryValue.Plain(value)
    private fun secret(value: String) = EntryValue.Encrypted(EncryptedValue.fromString(value))

    private fun loginEntry(view: PasswordView, binaries: List<BinaryReference>): Entry {
        val userName = view.username.ifBlank { view.email }
        val fields = buildList {
            add(BasicField.Title() to plain(view.name))
            add(BasicField.UserName() to plain(userName))
            add(BasicField.Password() to secret(view.password))
            add(BasicField.Url() to plain(view.website))
            add(BasicField.Notes() to plain(view.notes))
            if (view.email.isNotBlank() && view.email != userName) add(EMAIL_FIELD to plain(view.email))
            otpUri(view)?.let { add(OTP_FIELD to secret(it)) }
            view.customFields.filter { it.name !in RESERVED && it.name != EMAIL_FIELD }.forEach { field ->
                add(field.name to if (field.protected) secret(field.value) else plain(field.value))
            }
        }
        val customData = buildMap {
            if (view.favorite) put(FAVORITE_KEY, CustomDataValue("true"))
            if (view.category.isNotBlank()) put(CATEGORIES_KEY, CustomDataValue(view.category))
            if (view.websiteIcon.isNotBlank()) put(WEBSITE_ICON_KEY, CustomDataValue(view.websiteIcon))
            CustomFields.sshToJson(view.sshAgent)?.let { put(SSH_KEY, CustomDataValue(it)) }
        }
        return Entry(
            uuid = UUID.randomUUID(),
            icon = EntryIcon.fromKey(view.icon)?.let { icon -> PredefinedIcon.entries.firstOrNull { it.name == icon.kdbx } } ?: PredefinedIcon.Key,
            times = times(view.created, view.updated, view.expires),
            autoType = AutoTypeData(enabled = true, defaultSequence = view.autoType.ifBlank { null }),
            fields = EntryFields.of(*fields.toTypedArray()),
            tags = view.tags,
            binaries = binaries,
            customData = customData,
        )
    }

    /** KeePassXC keeps TOTP as an otpauth:// link in the "otp" attribute. */
    private fun otpUri(view: PasswordView): String? {
        val totp = view.totp.trim()
        if (Totp.parse(totp) == null) return null
        if (totp.startsWith("otpauth://", ignoreCase = true)) return totp
        val label = URLEncoder.encode(view.name.ifBlank { "SecVault" }, Charsets.UTF_8).replace("+", "%20")
        val secret = totp.replace(" ", "").uppercase()
        return "otpauth://totp/$label?secret=$secret&period=30&digits=6&algorithm=SHA1"
    }

    private fun cardEntry(card: CreditCardView) = Entry(
        uuid = UUID.randomUUID(),
        icon = PredefinedIcon.Money,
        times = times(card.created, card.updated),
        fields = EntryFields.of(
            BasicField.Title() to plain(card.name),
            BasicField.UserName() to plain(card.ownerName),
            BasicField.Password() to secret(card.pin),
            BasicField.Url() to plain(""),
            BasicField.Notes() to plain(card.notes),
            "Card Number" to secret(card.number),
            "CVC" to secret(card.cvc),
            "PIN" to secret(card.pin),
            "Expiry Date" to plain(card.expiryDate),
        ),
        customData = buildMap {
            put(TYPE_KEY, CustomDataValue("card"))
            if (card.favorite) put(FAVORITE_KEY, CustomDataValue("true"))
        }
    )

    private fun noteEntry(note: NoteView) = Entry(
        uuid = UUID.randomUUID(),
        icon = PredefinedIcon.Note,
        times = times(note.created, note.updated),
        fields = EntryFields.of(
            BasicField.Title() to plain(note.title),
            BasicField.UserName() to plain(""),
            BasicField.Password() to secret(""),
            BasicField.Url() to plain(""),
            BasicField.Notes() to plain(note.content),
        ),
        customData = buildMap {
            put(TYPE_KEY, CustomDataValue("note"))
            if (note.favorite) put(FAVORITE_KEY, CustomDataValue("true"))
        }
    )

    fun encode(db: KeePassDatabase): ByteArray = ByteArrayOutputStream().also { db.encode(it) }.toByteArray()

    // ---------------------------------------------------------------- import

    fun decode(bytes: ByteArray, credentials: Credentials): KeePassDatabase =
        KeePassDatabase.decode(ByteArrayInputStream(bytes), credentials)

    /** Reads every entry outside the recycle bin. */
    fun read(db: KeePassDatabase): Content {
        val recycleBin = db.content.meta.recycleBinUuid.takeIf { db.content.meta.recycleBinEnabled }
        val binaries = db.binaries
        val logins = mutableListOf<Login>()
        val cards = mutableListOf<CreditCardView>()
        val notes = mutableListOf<NoteView>()

        fun visit(group: Group, path: String) {
            if (recycleBin != null && group.uuid == recycleBin) return
            group.entries.forEach { entry ->
                when (entry.customData[TYPE_KEY]?.value) {
                    "card" -> cards += readCard(entry)
                    "note" -> notes += readNote(entry)
                    else -> logins += Login(
                        readLogin(entry, path),
                        entry.binaries.mapNotNull { ref -> binaries[ref.hash]?.let { ref.name to it.getContent() } }
                    )
                }
            }
            group.groups.forEach { child -> visit(child, if (path.isEmpty()) child.name else "$path/${child.name}") }
        }
        visit(db.content.group, "")
        return Content(logins, cards, notes)
    }

    private fun EntryFields.text(key: String): String = this[key]?.content.orEmpty()

    private fun LocalDateTime?.orNow() = this ?: LocalDateTime.now()
    private fun Instant?.local(): LocalDateTime? = this?.atZone(ZoneId.systemDefault())?.toLocalDateTime()

    private fun readLogin(entry: Entry, path: String): PasswordView {
        val f = entry.fields
        val userName = f.text(BasicField.UserName())
        var email = f.text(EMAIL_FIELD)
        var username = userName
        if (email.isBlank() && '@' in userName && ' ' !in userName) {
            email = userName; username = ""
        }
        val custom = f.filterKeys { it !in RESERVED && it != EMAIL_FIELD }.map { (name, value) ->
            CustomField(name, value.content, protected = value is EntryValue.Encrypted)
        }
        val created = entry.times?.creationTime.local().orNow()
        return PasswordView(
            id = UUID.randomUUID(),
            name = f.text(BasicField.Title()).ifBlank { "Untitled" },
            username = username,
            email = email.lowercase(),
            password = f.text(BasicField.Password()),
            website = f.text(BasicField.Url()),
            websiteIcon = entry.customData[WEBSITE_ICON_KEY]?.value.orEmpty(),
            category = entry.customData[CATEGORIES_KEY]?.value.orEmpty()
                .split(",").filter { name -> PasswordCategory.entries.any { it.name == name.trim() } }.joinToString(","),
            totp = readTotp(f),
            autoType = entry.autoType?.defaultSequence.orEmpty(),
            favorite = entry.customData[FAVORITE_KEY]?.value == "true",
            created = created,
            updated = entry.times?.lastModificationTime.local() ?: created,
            notes = f.text(BasicField.Notes()),
            expires = entry.times?.takeIf { it.expires }?.expiryTime?.atZone(ZoneId.systemDefault())?.toLocalDate(),
            customFields = custom,
            group = Groups.normalize(path),
            tags = entry.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() },
            icon = EntryIcon.fromKdbx(entry.icon.name)?.key.orEmpty(),
            sshAgent = CustomFields.sshFromJson(entry.customData[SSH_KEY]?.value),
        )
    }

    /** KeePassXC "otp", KeePassXC 2.5's "TOTP Seed"/"TOTP Settings", or KeePass 2.47's "TimeOtp-Secret-Base32". */
    private fun readTotp(f: EntryFields): String {
        f.text(OTP_FIELD).takeIf { it.isNotBlank() }?.let { return it.trim() }
        f.text("TimeOtp-Secret-Base32").takeIf { it.isNotBlank() }?.let { secret ->
            val digits = f.text("TimeOtp-Length").ifBlank { "6" }
            val period = f.text("TimeOtp-Period").ifBlank { "30" }
            val algorithm = f.text("TimeOtp-Algorithm").removePrefix("HMAC-").ifBlank { "SHA1" }
            return "otpauth://totp/SecVault?secret=${secret.replace(" ", "")}&digits=$digits&period=$period&algorithm=$algorithm"
        }
        f.text("TOTP Seed").takeIf { it.isNotBlank() }?.let { seed ->
            val (period, digits) = f.text("TOTP Settings").split(";").let { (it.getOrNull(0) ?: "30") to (it.getOrNull(1) ?: "6") }
            if (digits.toIntOrNull() == null) return ""   // Steam codes aren't supported.
            return "otpauth://totp/SecVault?secret=${seed.replace(" ", "")}&digits=$digits&period=$period"
        }
        return ""
    }

    private fun readCard(entry: Entry): CreditCardView {
        val f = entry.fields
        val created = entry.times?.creationTime.local().orNow()
        return CreditCardView(
            id = UUID.randomUUID(), name = f.text(BasicField.Title()), ownerId = UUID(0, 0),
            ownerName = f.text(BasicField.UserName()), number = f.text("Card Number"), cvc = f.text("CVC"),
            pin = f.text("PIN"), expiryDate = f.text("Expiry Date"), notes = f.text(BasicField.Notes()),
            favorite = entry.customData[FAVORITE_KEY]?.value == "true",
            created = created, updated = entry.times?.lastModificationTime.local() ?: created
        )
    }

    private fun readNote(entry: Entry): NoteView {
        val created = entry.times?.creationTime.local().orNow()
        return NoteView(
            id = UUID.randomUUID(), title = entry.fields.text(BasicField.Title()), content = entry.fields.text(BasicField.Notes()),
            favorite = entry.customData[FAVORITE_KEY]?.value == "true",
            created = created, updated = entry.times?.lastModificationTime.local() ?: created
        )
    }
}

/**
 * Exports the vault to, and imports from, KeePass .kdbx files.
 */
class KdbxService(
    private val appState: AppState,
    private val vaultMapper: VaultMapper,
    private val db: Database,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val logger = LoggerFactory.getLogger(KdbxService::class.java)

    /** The vault's live entries as a KDBX 4 file protected with [password] and optional [keyFile]. */
    suspend fun export(password: String, keyFile: ByteArray?): Result<ByteArray> = withContext(dispatcher) {
        val userId = SecurityContext.getUserId ?: return@withContext Result.Error("No authenticated user.")
        if (!appState.isMasterPasswordPresent()) return@withContext Result.Error("The vault is locked.")
        if (password.isEmpty() && keyFile == null) return@withContext Result.Error("Set a password or a key file for the KeePass file.")
        try {
            val content = transaction(db) {
                val logins = Password.find { (PasswordsTable.user eq userId) and (PasswordsTable.deleted eq false) }.map { p ->
                    val attachments = PasswordAttachment.find { PasswordAttachmentsTable.password eq p.id }.mapNotNull { a ->
                        val name = vaultMapper.toView(a).name
                        runCatching { name to appState.decryptBytes(a.data) }.getOrNull()
                    }
                    KdbxMapping.Login(vaultMapper.toView(p), attachments)
                }.filter { it.view.readable }
                val cards = CreditCard.find { (CreditCardTable.user eq userId) and (CreditCardTable.deleted eq false) }
                    .map(vaultMapper::toView).filter { it.readable }
                val notes = Note.find { (NotesTable.user eq userId) and (NotesTable.deleted eq false) }
                    .map(vaultMapper::toView).filter { it.readable }
                KdbxMapping.Content(logins, cards, notes)
            }
            val bytes = KdbxMapping.encode(KdbxMapping.build(content, KdbxMapping.credentials(password, keyFile)))
            content.logins.forEach { login -> login.attachments.forEach { it.second.fill(0) } }
            Result.Success(bytes)
        } catch (e: Exception) {
            logger.error(e.message, e)
            Result.Error("KeePass export failed: ${e.message}")
        }
    }

    /** Imports a .kdbx file. Logins already in the vault (same title and username) are skipped. */
    suspend fun import(file: ByteArray, password: String, keyFile: ByteArray?): Result<String> = withContext(dispatcher) {
        val user = SecurityContext.authenticatedUser ?: return@withContext Result.Error("No authenticated user.")
        if (!appState.isMasterPasswordPresent()) return@withContext Result.Error("The vault is locked.")

        val content = try {
            KdbxMapping.read(KdbxMapping.decode(file, KdbxMapping.credentials(password, keyFile)))
        } catch (e: Exception) {
            logger.warn("KDBX import failed: {}", e.toString())
            return@withContext Result.Error(
                when (e) {
                    is app.keemobile.kotpass.errors.CryptoError.InvalidKey -> "Wrong password or key file for this KeePass file."
                    is app.keemobile.kotpass.errors.KeyfileError -> "That key file can't be read."
                    is app.keemobile.kotpass.errors.FormatError.UnknownFormat -> "That isn't a KeePass (.kdbx) file."
                    is app.keemobile.kotpass.errors.FormatError.UnsupportedVersion -> "This KeePass file version isn't supported (KDBX 3.1 and 4.x are)."
                    else -> "Couldn't read the KeePass file: ${e.message ?: e::class.simpleName}"
                }
            )
        }

        try {
            var logins = 0
            var cards = 0
            var notes = 0
            var duplicates = 0
            transaction(db) {
                val owner = User.findById(user.id.value) ?: throw IllegalStateException("User not found")
                val existing = Password.find { PasswordsTable.user eq owner.id }.map(vaultMapper::toView)
                    .map { key(it.name, it.username.ifBlank { it.email }) }.toMutableSet()
                val now = LocalDateTime.now()

                content.logins.forEach { login ->
                    val v = login.view
                    if (!existing.add(key(v.name, v.username.ifBlank { v.email }))) {
                        duplicates++; return@forEach
                    }
                    val entry = Password.new {
                        this.user = owner
                        name = vaultMapper.encrypt(v.name)
                        username = vaultMapper.encryptOptional(v.username)
                        email = vaultMapper.encryptOptional(v.email)
                        this.password = vaultMapper.encrypt(v.password)
                        website = vaultMapper.encryptOptional(v.website)
                        websiteIcon = vaultMapper.encryptOptional(v.websiteIcon)
                        passwordCategory = vaultMapper.encryptOptional(v.category)
                        totp = vaultMapper.encryptOptional(v.totp.takeIf { Totp.parse(it) != null })
                        autoType = vaultMapper.encryptOptional(v.autoType)
                        this.notes = vaultMapper.encryptOptional(v.notes)
                        expires = vaultMapper.encryptOptional(v.expires?.toString())
                        customFields = vaultMapper.encryptOptional(CustomFields.toJson(v.customFields))
                        groupPath = vaultMapper.encryptOptional(v.group)
                        tags = vaultMapper.encryptOptional(Tags.format(v.tags))
                        icon = vaultMapper.encryptOptional(v.icon)
                        sshAgent = vaultMapper.encryptOptional(CustomFields.sshToJson(v.sshAgent))
                        favorite = v.favorite
                        creationDateTime = v.created; createdBy = owner.userName
                        lastUpdateDateTime = now; lastUpdatedBy = owner.userName; version = 1
                    }
                    login.attachments.forEach { (fileName, bytes) ->
                        PasswordAttachment.new {
                            this.password = entry
                            name = vaultMapper.encrypt(fileName)
                            size = bytes.size.toLong()
                            data = appState.encryptBytes(bytes)
                            created = now
                        }
                        bytes.fill(0)
                    }
                    logins++
                }

                content.cards.forEach { c ->
                    CreditCard.new {
                        this.user = owner
                        this.owner = owner
                        name = vaultMapper.encrypt(c.name.ifBlank { "Card" })
                        number = vaultMapper.encrypt(c.number)
                        cvc = vaultMapper.encrypt(c.cvc)
                        pin = vaultMapper.encryptOptional(c.pin)
                        expiryDate = vaultMapper.encrypt(c.expiryDate)
                        this.notes = vaultMapper.encryptOptional(c.notes)
                        favorite = c.favorite
                        creationDateTime = c.created; createdBy = owner.userName
                        lastUpdateDateTime = now; lastUpdatedBy = owner.userName; version = 1
                    }
                    cards++
                }

                content.notes.forEach { n ->
                    Note.new {
                        this.user = owner
                        title = vaultMapper.encrypt(n.title.ifBlank { "Note" })
                        this.content = vaultMapper.encrypt(n.content)
                        favorite = n.favorite
                        creationDateTime = n.created; createdBy = owner.userName
                        lastUpdateDateTime = now; lastUpdatedBy = owner.userName; version = 1
                    }
                    notes++
                }
            }
            Result.Success(buildString {
                append("Imported $logins login${if (logins == 1) "" else "s"}")
                if (cards > 0) append(", $cards card${if (cards == 1) "" else "s"}")
                if (notes > 0) append(", $notes note${if (notes == 1) "" else "s"}")
                if (duplicates > 0) append("; skipped $duplicates already in your vault")
                append(".")
            })
        } catch (e: Exception) {
            logger.error(e.message, e)
            Result.Error("KeePass import failed: ${e.message}")
        }
    }

    private fun key(name: String, username: String) = "${name.trim().lowercase()}\u0000${username.trim().lowercase()}"
}
