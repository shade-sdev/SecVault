package core.service

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import core.models.view.CustomField
import core.models.view.SshAgentSettings

/**
 * Stores a login's custom fields as one JSON value, so they're encrypted together.
 */
object CustomFields {

    private val mapper = jacksonObjectMapper()

    /** JSON for [fields], or null when there are none (blank names are dropped). */
    fun toJson(fields: List<CustomField>): String? {
        val kept = fields.map { it.copy(name = it.name.trim()) }.filter { it.name.isNotEmpty() }
        return if (kept.isEmpty()) null else mapper.writeValueAsString(kept)
    }

    /** Parses [json]; empty or unreadable values give an empty list. */
    fun fromJson(json: String?): List<CustomField> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { mapper.readValue<List<CustomField>>(json) }.getOrDefault(emptyList())
    }

    /** JSON for SSH agent settings; null when there's no key attachment. */
    fun sshToJson(settings: SshAgentSettings?): String? =
        settings?.takeIf { it.attachment.isNotBlank() }?.let { mapper.writeValueAsString(it) }

    fun sshFromJson(json: String?): SshAgentSettings? {
        if (json.isNullOrBlank()) return null
        return runCatching { mapper.readValue<SshAgentSettings>(json) }.getOrNull()?.takeIf { it.attachment.isNotBlank() }
    }
}

/**
 * Group paths: segments separated by "/", e.g. "Work/Servers". The empty path is the top level.
 */
object Groups {
    fun normalize(path: String): String =
        path.split('/', '\\').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("/")

    /** The group and all of its parents: "A/B/C" gives "A", "A/B", "A/B/C". */
    fun withParents(path: String): List<String> {
        val parts = normalize(path).split('/').filter { it.isNotEmpty() }
        return parts.indices.map { parts.subList(0, it + 1).joinToString("/") }
    }

    /** True if [path] is [group] or inside it. */
    fun isWithin(path: String, group: String): Boolean {
        val p = normalize(path).lowercase()
        val g = normalize(group).lowercase()
        return g.isEmpty() || p == g || p.startsWith("$g/")
    }

    fun name(path: String): String = normalize(path).substringAfterLast('/')

    fun depth(path: String): Int = normalize(path).count { it == '/' }
}

/** Tags: trimmed, de-duplicated (ignoring case), stored comma-separated. */
object Tags {
    fun parse(value: String?): List<String> =
        value.orEmpty().split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

    fun format(tags: List<String>): String? = tags.joinToString(", ").ifEmpty { null }
}
