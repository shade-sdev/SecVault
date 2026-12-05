package core

import java.util.*

/** The version SecVault was built as (applicationVersion in gradle.properties), e.g. "0.7.3". */
object AppVersion {

    val current: String by lazy {
        runCatching {
            AppVersion::class.java.getResourceAsStream("/version.properties")?.use { stream ->
                Properties().apply { load(stream) }.getProperty("version")?.trim()
            }
        }.getOrNull().takeUnless { it.isNullOrEmpty() } ?: "dev"
    }

    /** "v0.7.3", or "dev build" when the version isn't known. */
    val label: String get() = if (current == "dev") "dev build" else "v$current"
}
