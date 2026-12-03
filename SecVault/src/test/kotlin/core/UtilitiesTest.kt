package core

import core.security.PasswordStrength
import core.windows.WindowsAuth
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UtilitiesTest {

    @Test
    fun `windows sign-in names are split for LogonUser`() {
        assertEquals(WindowsAuth.Identity("bob", "."), WindowsAuth.parseIdentity("bob"))
        assertEquals(WindowsAuth.Identity("bob", "CORP"), WindowsAuth.parseIdentity("CORP\\bob"))
        assertEquals(WindowsAuth.Identity("bob", "."), WindowsAuth.parseIdentity(".\\bob"))
        assertEquals(WindowsAuth.Identity("bob@outlook.com", null), WindowsAuth.parseIdentity(" bob@outlook.com "))
    }

    @Test
    fun `password strength ranks weak and strong passwords`() {
        assertEquals(0, PasswordStrength.evaluate("").percent)
        assertTrue(PasswordStrength.evaluate("password").percent < 30)
        assertTrue(PasswordStrength.evaluate("abcdefgh").percent < PasswordStrength.evaluate("k9#Lq2!vZ").percent)
        assertEquals("Strong", PasswordStrength.evaluate("T7!vQ#2p9xL@m4Rz&8wN").label)
    }

    @Test
    fun `relative database paths resolve against the app folder`() {
        assertEquals("jdbc:sqlite:" + File(AppPaths.baseDir, "secvault.db").path, AppPaths.resolveJdbcUrl("jdbc:sqlite:secvault.db"))
        val absolute = File(System.getProperty("java.io.tmpdir"), "x.db").absolutePath
        assertEquals("jdbc:sqlite:$absolute", AppPaths.resolveJdbcUrl("jdbc:sqlite:$absolute"))
        assertEquals("jdbc:sqlite::memory:", AppPaths.resolveJdbcUrl("jdbc:sqlite::memory:"))
    }

    @Test
    fun `note formatting from the editor toolbar survives saving as markdown`() {
        val source = listOf("**bold** *italic* ~~gone~~ `code`", "", "- one", "- two", "", "1. first", "2. second")
            .joinToString("\n")
        val markdown = com.mohamedrejeb.richeditor.model.RichTextState().setMarkdown(source).toMarkdown()
        listOf("**bold**", "*italic*", "~~gone~~", "`code`", "- one", "- two", "1. first", "2. second").forEach {
            assertTrue(it in markdown, "'$it' missing from: $markdown")
        }
        // A second round trip is stable.
        assertEquals(markdown, com.mohamedrejeb.richeditor.model.RichTextState().setMarkdown(markdown).toMarkdown())
    }

}
