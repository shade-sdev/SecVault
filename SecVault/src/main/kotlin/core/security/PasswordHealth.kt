package core.security

import core.models.view.PasswordView
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.time.Duration
import java.time.LocalDateTime
import java.util.*

/**
 * Password health report: weak, reused, old, expired and (optionally) breached passwords.
 */
object PasswordHealth {

    enum class Kind(val label: String) {
        BREACHED("Found in a data breach"),
        EXPIRED("Past its expiry date"),
        REUSED("Reused"),
        WEAK("Weak"),
        OLD("Not changed in over a year"),
    }

    data class Issue(
        val entry: PasswordView,
        val kinds: Set<Kind>,
        val strength: Int,
        val reusedWith: Int,
        val breachCount: Int?,
    )

    data class Report(val total: Int, val issues: List<Issue>, val breachesChecked: Boolean) {
        fun count(kind: Kind) = issues.count { kind in it.kinds }

        /** Share of logins with no problems, 0-100. */
        val score: Int get() = if (total == 0) 100 else ((total - issues.size) * 100) / total
    }

    const val OLD_AFTER_DAYS = 365L

    fun analyze(
        entries: List<PasswordView>,
        now: LocalDateTime = LocalDateTime.now(),
        breaches: Map<UUID, Int>? = null,
    ): Report {
        val usable = entries.filter { it.readable && it.password.isNotEmpty() }
        val reuse = usable.groupingBy { it.password }.eachCount()

        val issues = usable.mapNotNull { entry ->
            val strength = PasswordStrength.evaluate(entry.password).percent
            val reusedWith = (reuse[entry.password] ?: 1) - 1
            val breachCount = breaches?.get(entry.id)
            val kinds = buildSet {
                if (breachCount != null && breachCount > 0) add(Kind.BREACHED)
                if (entry.isExpired(now.toLocalDate())) add(Kind.EXPIRED)
                if (reusedWith > 0) add(Kind.REUSED)
                if (strength < 50) add(Kind.WEAK)
                if (entry.updated.isBefore(now.minusDays(OLD_AFTER_DAYS))) add(Kind.OLD)
            }
            if (kinds.isEmpty()) null else Issue(entry, kinds, strength, reusedWith, breachCount)
        }.sortedWith(compareBy<Issue> { it.kinds.minOf { k -> k.ordinal } }.thenBy { it.entry.name.lowercase() })

        return Report(usable.size, issues, breachesChecked = breaches != null)
    }
}

/**
 * Checks passwords against Have I Been Pwned's Pwned Passwords range API using k-anonymity:
 * only the first 5 hex characters of each password's SHA-1 hash are sent, and the response is padded,
 * so neither the password nor its full hash leaves the device.
 */
class BreachChecker(
    private val fetchRange: (String) -> String = ::fetchFromHibp,
) {

    /** Number of times each entry's password appears in known breaches (0 = not found). */
    fun check(entries: List<PasswordView>): Map<UUID, Int> {
        val byHash = entries.filter { it.password.isNotEmpty() }.groupBy { sha1(it.password) }
        val result = mutableMapOf<UUID, Int>()
        byHash.keys.groupBy { it.take(5) }.forEach { (prefix, hashes) ->
            val counts = fetchRange(prefix).lineSequence()
                .mapNotNull { line ->
                    val parts = line.trim().split(':')
                    if (parts.size == 2) parts[0].uppercase() to (parts[1].trim().toIntOrNull() ?: 0) else null
                }
                .toMap()
            hashes.forEach { hash ->
                val count = counts[hash.substring(5)] ?: 0
                byHash.getValue(hash).forEach { result[it.id] = count }
            }
        }
        return result
    }

    companion object {
        fun sha1(text: String): String =
            MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02X".format(it) }

        private val client by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build() }

        private fun fetchFromHibp(prefix: String): String {
            val request = HttpRequest.newBuilder(URI("https://api.pwnedpasswords.com/range/$prefix"))
                .header("Add-Padding", "true")
                .header("User-Agent", "SecVault-password-manager")
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            check(response.statusCode() == 200) { "Breach check failed (HTTP ${response.statusCode()})" }
            return response.body()
        }
    }
}
