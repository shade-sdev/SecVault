package core

import java.nio.file.Files
import kotlin.test.*

class UpdateCheckTest {

    @Test
    fun `versions compare numerically`() {
        assertTrue(UpdateCheck.isNewer("0.7.6", "0.7.5"))
        assertTrue(UpdateCheck.isNewer("0.7.10", "0.7.9"))
        assertTrue(UpdateCheck.isNewer("1.0", "0.9.9"))
        assertFalse(UpdateCheck.isNewer("0.7.5", "0.7.5"))
        assertFalse(UpdateCheck.isNewer("0.7.4", "0.7.5"))
        assertFalse(UpdateCheck.isNewer("garbage", "0.7.5"))
        assertFalse(UpdateCheck.isNewer("0.8.0", "dev"))
    }

    @Test
    fun `no update offer outside an installed build`() {
        // Tests don't run from an installed copy, so there is no updater to hand over to.
        assertNull(UpdateCheck.newerVersion("0.0.1"))
    }

    @Test
    fun `app json carries the running version`() {
        val dir = Files.createTempDirectory("secvault-appjson").toFile().apply { deleteOnExit() }
        UpdaterBootstrap.writeAppJson(dir, "1.2.3")
        val json = com.fasterxml.jackson.databind.ObjectMapper().readTree(dir.resolve("app.json"))
        assertEquals("1.2.3", json["version"].asText())
        assertEquals("SecVault", json["name"].asText())
    }
}
