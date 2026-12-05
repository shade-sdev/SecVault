package core

import java.io.File
import java.util.*
import kotlin.test.Test
import kotlin.test.assertEquals

class AppVersionTest {

    @Test
    fun `version comes from applicationVersion in gradle properties`() {
        val expected = File("gradle.properties").inputStream().use { Properties().apply { load(it) } }
            .getProperty("applicationVersion").trim()
        assertEquals(expected, AppVersion.current)
        assertEquals("v$expected", AppVersion.label)
    }
}
