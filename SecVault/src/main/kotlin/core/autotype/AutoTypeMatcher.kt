package core.autotype

import core.models.view.PasswordView
import java.net.URI

/**
 * Finds the logins that belong to a window, from its title.
 *
 * A login matches when the window title contains its website's domain (e.g. "github.com", or "github" as a
 * whole word for browser titles like "Sign in to GitHub") or its name. Domain matches rank first.
 */
object AutoTypeMatcher {

    /** Browsers append their own name, e.g. "Sign in - Google Chrome"; it must not match a login for google.com. */
    private val browserSuffix = Regex(
        """\s+[-–—]\s+(google chrome|mozilla firefox|firefox|microsoft\s?edge|brave|opera|vivaldi|chromium|arc)(\s.*)?$"""
    )

    fun match(windowTitle: String, entries: List<PasswordView>): List<PasswordView> {
        val title = windowTitle.lowercase().replace('​', ' ').replace(browserSuffix, "")
        if (title.isBlank()) return emptyList()

        return entries.mapNotNull { entry ->
            val score = score(title, entry)
            if (score > 0) entry to score else null
        }.sortedWith(compareByDescending<Pair<PasswordView, Int>> { it.second }.thenBy { it.first.name.lowercase() })
            .map { it.first }
    }

    private fun score(title: String, entry: PasswordView): Int {
        val host = host(entry.website)
        if (host != null) {
            if (host in title) return 3
            val label = host.substringBeforeLast('.').substringAfterLast('.')
            if (label.length >= 3 && Regex("""\b${Regex.escape(label)}\b""").containsMatchIn(title)) return 2
        }
        val name = entry.name.lowercase().trim()
        if (name.length >= 3 && name in title) return 1
        return 0
    }

    /** "https://www.github.com/login" -> "github.com". */
    fun host(website: String): String? {
        if (website.isBlank()) return null
        val withScheme = if ("://" in website) website else "https://$website"
        return runCatching { URI(withScheme).host }.getOrNull()
            ?.lowercase()?.removePrefix("www.")?.takeIf { '.' in it }
    }

}
