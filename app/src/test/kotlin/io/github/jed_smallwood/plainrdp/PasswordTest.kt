package io.github.jed_smallwood.plainrdp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator

class PasswordTest {
    private fun newKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val key = newKey()

    @Test fun opensWhatItSealed() {
        for (password in listOf("hunter2", "", "pässwörd 😀")) {
            assertEquals(password, PasswordStore.open(key, "a", PasswordStore.seal(key, "a", password)))
        }
    }

    @Test fun neverTheSameTwice() {
        assertNotEquals(PasswordStore.seal(key, "a", "x"), PasswordStore.seal(key, "a", "x"))
    }

    @Test fun refusesAnythingElse() {
        val sealed = PasswordStore.seal(key, "a", "hunter2")
        fun refuses(open: () -> Unit) {
            assertThrows(GeneralSecurityException::class.java) { open() }
        }
        refuses { PasswordStore.open(key, "b", sealed) }
        refuses { PasswordStore.open(newKey(), "a", sealed) }
        refuses { PasswordStore.open(key, "a", "A" + sealed.drop(1).reversed()) }
        refuses { PasswordStore.open(key, "a", "not base64!") }
        refuses { PasswordStore.open(key, "a", "") }
    }
}
