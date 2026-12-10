package core

import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdaterBootstrapTest {

    private fun tempDir(): File = Files.createTempDirectory("secvault-updater").toFile().apply { deleteOnExit() }

    @Test
    fun `staged updater replaces the installed one`() {
        val dir = tempDir()
        File(dir, UpdaterBootstrap.UPDATER).writeText("old")
        File(dir, UpdaterBootstrap.STAGED_UPDATER).writeText("new")

        assertTrue(UpdaterBootstrap.installUpdater(dir, bundled = null, attempts = 1, waitMillis = 0))
        assertEquals("new", File(dir, UpdaterBootstrap.UPDATER).readText())
        assertFalse(File(dir, UpdaterBootstrap.STAGED_UPDATER).exists())
    }

    @Test
    fun `fresh install without an updater gets one`() {
        val dir = tempDir()
        File(dir, UpdaterBootstrap.STAGED_UPDATER).writeText("new")
        assertTrue(UpdaterBootstrap.installUpdater(dir, bundled = null, attempts = 1, waitMillis = 0))
        assertEquals("new", File(dir, UpdaterBootstrap.UPDATER).readText())
    }

    @Test
    fun `nothing staged does nothing`() {
        val dir = tempDir()
        File(dir, UpdaterBootstrap.UPDATER).writeText("old")
        assertFalse(UpdaterBootstrap.installUpdater(dir, bundled = null, attempts = 1, waitMillis = 0))
        assertEquals("old", File(dir, UpdaterBootstrap.UPDATER).readText())
    }

    @Test
    fun `waits while the old updater is still running`() {
        val dir = tempDir()
        val installed = File(dir, UpdaterBootstrap.UPDATER).apply { writeText("old") }
        File(dir, UpdaterBootstrap.STAGED_UPDATER).writeText("new")

        // An open handle locks the file on Windows, like a running .exe; release it shortly after.
        val handle = FileInputStream(installed)
        Thread { Thread.sleep(600); handle.close() }.start()

        assertTrue(UpdaterBootstrap.installUpdater(dir, bundled = null, attempts = 20, waitMillis = 100))
        assertEquals("new", installed.readText())
    }

    @Test
    fun `bundled updater is copied next to SecVault when missing or different`() {
        val dir = tempDir()
        val bundled = File(tempDir(), UpdaterBootstrap.UPDATER).apply { writeText("v2") }

        assertTrue(UpdaterBootstrap.installUpdater(dir, bundled, attempts = 1, waitMillis = 0))
        assertEquals("v2", File(dir, UpdaterBootstrap.UPDATER).readText())
        assertTrue(bundled.exists(), "the bundled copy stays in the app resources")

        // Same content: nothing to do.
        assertFalse(UpdaterBootstrap.installUpdater(dir, bundled, attempts = 1, waitMillis = 0))

        bundled.writeText("v3")
        assertTrue(UpdaterBootstrap.installUpdater(dir, bundled, attempts = 1, waitMillis = 0))
        assertEquals("v3", File(dir, UpdaterBootstrap.UPDATER).readText())
        assertFalse(File(dir, "${UpdaterBootstrap.UPDATER}.partial").exists())
    }
}
