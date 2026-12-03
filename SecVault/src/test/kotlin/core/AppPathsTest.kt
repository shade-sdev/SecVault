package core

import java.io.File
import java.nio.file.Files
import kotlin.test.*

class AppPathsTest {

    private fun tempDir(): File = Files.createTempDirectory("secvault-paths").toFile().apply { deleteOnExit() }

    @Test
    fun `old database is copied next to the app`() {
        val oldDir = tempDir()
        val appDir = tempDir()
        File(oldDir, "secvault.db").writeText("vault")
        File(oldDir, "secvault.db-wal").writeText("wal")

        val target = File(appDir, "secvault.db")
        AppPaths.adoptLegacyDatabase(target, File(oldDir, "secvault.db"))

        assertEquals("vault", target.readText())
        assertEquals("wal", File(appDir, "secvault.db-wal").readText())
        assertTrue(File(oldDir, "secvault.db").exists(), "the original stays as a backup")
    }

    @Test
    fun `existing database next to the app is never overwritten`() {
        val oldDir = tempDir()
        val appDir = tempDir()
        File(oldDir, "secvault.db").writeText("old")
        val target = File(appDir, "secvault.db").apply { writeText("current") }

        AppPaths.adoptLegacyDatabase(target, File(oldDir, "secvault.db"))
        assertEquals("current", target.readText())
    }

    @Test
    fun `nothing to copy does nothing`() {
        val target = File(tempDir(), "secvault.db")
        AppPaths.adoptLegacyDatabase(target, File(tempDir(), "secvault.db"))
        assertFalse(target.exists())
    }
}
