package ui

import core.platform.OsAuth
import core.platform.Platform
import ui.validators.LoginFormFieldName
import ui.validators.RegisterFieldName
import ui.validators.loginFormValidator
import ui.validators.registerFormValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SignInFormTest {

    @Test
    fun `login form starts with the suggested username`() {
        val form = loginFormValidator("alice")
        assertEquals("alice", form.getField(LoginFormFieldName.USERNAME)!!.value.value)
    }

    @Test
    fun `login accepts an empty OS password but still needs the master password`() {
        val form = loginFormValidator("alice")
        form.validateAllFields()
        assertFalse(form.isValid(), "master password is required")

        form.getField(LoginFormFieldName.MASTER_PASSWORD)!!.value.value = "correct horse"
        form.validateAllFields()
        assertTrue(form.isValid(), "an account with no OS password leaves that field empty")
    }

    @Test
    fun `register form starts with the suggested username and allows an empty OS password`() {
        val form = registerFormValidator("alice")
        assertEquals("alice", form.getField(RegisterFieldName.USERNAME)!!.value.value)

        form.getField(RegisterFieldName.EMAIL)!!.value.value = "alice@example.com"
        form.validateAllFields()
        assertTrue(form.isValid())
    }

    @Test
    fun `the current account name is never blank`() {
        val name = OsAuth.currentAccountName()
        assertTrue(name.isNotBlank())
        if (Platform.isWindows) assertFalse(name.startsWith("\\"), "no empty domain prefix: $name")
    }
}
