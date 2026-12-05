package core.service

import core.models.EntryIcon
import core.models.PasswordCategory

/**
 * Reads the Excel export of PassWraith (files named PassCrypt<date>.xlsx): one sheet with the columns
 * Username, Password, Websitename, URL and Notes.
 *
 * PassWraith has no groups, tags, icons or separate email field, so they're worked out here: a username that is an
 * email address goes to Email, and the group, tags, icon and category come from [SiteClassifier]. Every imported
 * login is tagged "passwraith" so the batch is easy to find, and logins without a password get "no-password".
 */
object PassWraithImport {

    const val TAG = "passwraith"
    const val NO_PASSWORD_TAG = "no-password"

    private val COLUMNS = listOf("username", "password", "websitename", "url")
    private val EMAIL = Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""")

    /** One row of the export, as text. */
    data class Row(val username: String, val password: String, val siteName: String, val url: String, val notes: String)

    data class Login(
        val name: String,
        val username: String,
        val email: String,
        val password: String,
        val website: String,
        val notes: String,
        val group: String,
        val tags: List<String>,
        val icon: EntryIcon?,
        val category: PasswordCategory?,
    )

    /** True for a header row with PassWraith's columns (in any order and case). */
    fun matches(header: List<String>): Boolean {
        val names = header.map { it.trim().lowercase() }
        return COLUMNS.all { it in names }
    }

    /** Index of each PassWraith column in [header]; Notes may be missing. */
    fun columns(header: List<String>): Map<String, Int> {
        val names = header.map { it.trim().lowercase() }
        return (COLUMNS + "notes").associateWith { names.indexOf(it) }.filterValues { it >= 0 }
    }

    /** A SecVault login for [row], or null for a row with nothing to import. */
    fun toLogin(row: Row): Login? {
        val user = row.username.trim()
        val site = row.siteName.trim()
        val rawUrl = row.url.trim()
        if (user.isEmpty() && site.isEmpty() && rawUrl.isEmpty() && row.password.isEmpty()) return null

        val validUrl = rawUrl.takeIf { SiteClassifier.looksLikeUrl(it) }?.let(SiteClassifier::withScheme).orEmpty()
        val guess = SiteClassifier.classify(site, validUrl)
        val isEmail = EMAIL.matches(user)

        // Text in the URL column that isn't an address ("pass key", "verification code") is kept in the notes.
        val notes = listOfNotNull(
            row.notes.takeIf { it.isNotBlank() },
            rawUrl.takeIf { it.isNotEmpty() && validUrl.isEmpty() }?.let { "From the URL field: $it" }
        ).joinToString("\n")

        // "instagram" → "Instagram" for known sites; other single lowercase words ("parsec") just get a capital.
        val tidySite = if (site.isNotEmpty() && site == site.lowercase() && ' ' !in site) site.replaceFirstChar { it.uppercase() } else site
        val name = guess.displayName.ifEmpty { tidySite }
            .ifEmpty { SiteClassifier.hostOf(validUrl) }
            .ifEmpty { user.substringBefore('@') }
            .ifEmpty { "Imported login" }

        return Login(
            name = name,
            username = if (isEmail) "" else user,
            email = if (isEmail) user.lowercase() else "",
            password = row.password,
            website = validUrl.ifEmpty { guess.url },
            notes = notes,
            group = guess.group,
            tags = Tags.parse(Tags.format(guess.tags + TAG + listOfNotNull(NO_PASSWORD_TAG.takeIf { row.password.isEmpty() }))),
            icon = guess.icon,
            category = guess.category,
        )
    }
}
