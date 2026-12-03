package core

import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import kotlin.test.*

class UpdaterBootstrapTest {

    private fun tempDir(): File = Files.createTempDirectory("secvault-updater").toFile().apply { deleteOnExit() }

    @Test
    fun `staged updater replaces the installed one`() {
        val dir = tempDir()
        File(dir, UpdaterBootstrap.UPDATER).writeText("old")
        File(dir, UpdaterBootstrap.STAGED_UPDATER).writeText("new")

        assertTrue(UpdaterBootstrap.installStagedUpdater(dir, attempts = 1, waitMillis = 0))
        assertEquals("new", File(dir, UpdaterBootstrap.UPDATER).readText())
        assertFalse(File(dir, UpdaterBootstrap.STAGED_UPDATER).exists())
    }

    @Test
    fun `fresh install without an updater gets one`() {
        val dir = tempDir()
        File(dir, UpdaterBootstrap.STAGED_UPDATER).writeText("new")
        assertTrue(UpdaterBootstrap.installStagedUpdater(dir, attempts = 1, waitMillis = 0))
        assertEquals("new", File(dir, UpdaterBootstrap.UPDATER).readText())
    }

    @Test
    fun `nothing staged does nothing`() {
        val dir = tempDir()
        File(dir, UpdaterBootstrap.UPDATER).writeText("old")
        assertFalse(UpdaterBootstrap.installStagedUpdater(dir, attempts = 1, waitMillis = 0))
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

        assertTrue(UpdaterBootstrap.installStagedUpdater(dir, attempts = 20, waitMillis = 100))
        assertEquals("new", installed.readText())
    }
}
