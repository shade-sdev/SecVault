package core

import core.models.view.PasswordView
import core.security.BreachChecker
import core.security.PasswordHealth
import java.time.LocalDateTime
import java.util.*
import kotlin.test.*

class PasswordHealthTest {

    private val now = LocalDateTime.of(2026, 12, 1, 12, 0)

    private fun entry(name: String, password: String, updated: LocalDateTime = now) =
        PasswordView(UUID.randomUUID(), name, "u", "", password, "", "", "", "", "", false, updated, updated)

    @Test
    fun `report finds weak, reused and old passwords`() {
        val strong = entry("Strong", "T7!vQ#2p9xL@m4Rz&8wN")
        val reusedA = entry("A", "k9#Lq2!vZ7pW@x4R")
        val reusedB = entry("B", "k9#Lq2!vZ7pW@x4R")
        val weak = entry("Weak", "password")
        val old = entry("Old", "Zx8!qR#4mP@2wL9v", updated = now.minusYears(2))

        val report = PasswordHealth.analyze(listOf(strong, reusedA, reusedB, weak, old), now)
        assertEquals(5, report.total)
        assertEquals(2, report.count(PasswordHealth.Kind.REUSED))
        assertEquals(1, report.count(PasswordHealth.Kind.WEAK))
        assertEquals(1, report.count(PasswordHealth.Kind.OLD))
        assertFalse(report.issues.any { it.entry == strong })
        assertEquals(20, report.score) // 1 of 5 healthy
        assertFalse(report.breachesChecked)
    }

    @Test
    fun `breach check sends only hash prefixes and reads counts`() {
        val leaked = entry("Leaked", "password")
        val safe = entry("Safe", "T7!vQ#2p9xL@m4Rz&8wN")
        val leakedHash = BreachChecker.sha1("password")
        assertEquals("5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8", leakedHash)

        val requested = mutableListOf<String>()
        val checker = BreachChecker { prefix ->
            requested += prefix
            // Padded response: other suffixes, plus the leaked one when asked for its prefix.
            buildString {
                appendLine("0000000000000000000000000000000000A:0")
                if (prefix == leakedHash.take(5)) appendLine("${leakedHash.substring(5)}:3730471")
            }
        }

        val counts = checker.check(listOf(leaked, safe))
        assertTrue(requested.all { it.length == 5 }, "only 5-character prefixes may be sent")
        assertEquals(3730471, counts[leaked.id])
        assertEquals(0, counts[safe.id])

        val report = PasswordHealth.analyze(listOf(leaked, safe), now, counts)
        assertTrue(report.breachesChecked)
        assertEquals(PasswordHealth.Kind.BREACHED, report.issues.first().kinds.minBy { it.ordinal })
    }
}
