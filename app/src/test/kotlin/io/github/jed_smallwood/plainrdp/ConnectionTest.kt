package io.github.jed_smallwood.plainrdp

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ConnectionTest {
    @Test fun savesAndLoads() {
        val connections = listOf(
            Connection("192.168.1.2:3390", "Büro \"2\"", "DOMAIN\\jo", AvatarColor.Teal),
            Connection("web", avatar = "a.png"),
            Connection("desk", desktopLogin = DesktopLogin()),
            Connection("desk", desktopLogin = DesktopLogin("jo")),
        )
        assertEquals(connections, ConnectionStore.decode(ConnectionStore.encode(connections)))
    }

    @Test fun fillsInWhatIsMissing() {
        val text = """{"version":1,"connections":[{"id":"a","host":"web","color":"Plaid"}]}"""
        assertEquals(listOf(Connection("web", id = "a")), ConnectionStore.decode(text))
    }

    @Test fun desktopLoginsTypeAPlainName() {
        assertEquals("jo", DesktopLogin("DOMAIN\\jo").typedName)
        assertEquals("jo", DesktopLogin(" jo ").typedName)
        assertEquals("", DesktopLogin("").typedName)
    }

    @Test fun refusesOtherFiles() {
        assertThrows(JSONException::class.java) { ConnectionStore.decode("") }
        assertThrows(JSONException::class.java) { ConnectionStore.decode("[]") }
    }

    /** The same cases as the Linux app's test. */
    @Test fun initialsMatchTheLinuxApp() {
        assertEquals("D1", initials("Dev01"))
        assertEquals("We", initials("web"))
        assertEquals("BS", initials("build server"))
        assertEquals("DP", initials("db-prod.example"))
        assertEquals("?", initials("  "))
    }

    @Test fun orderedByWhatIsShown() {
        val sorted = listOf(Connection("a", "Zoo"), Connection("mail"), Connection("z", "apple")).inOrder()
        assertEquals(listOf("apple", "mail", "Zoo"), sorted.map { it.title })
    }
}
