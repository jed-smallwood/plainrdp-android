package io.github.jed_smallwood.plainrdp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTest {
    @Test fun knownErrors() {
        assertEquals(R.string.sign_in_failed, classify("ERRCONNECT_LOGON_FAILURE", "")?.title)
        assertEquals(R.string.not_found, classify("ERRCONNECT_DNS_NAME_NOT_FOUND", "")?.title)
        assertEquals(R.string.no_answer, classify("ERRCONNECT_CONNECT_FAILED", "")?.title)
        assertEquals(R.string.not_secure, classify("ERRCONNECT_TLS_CONNECT_FAILED", "")?.title)
        assertEquals(R.string.access_denied, classify("ERRCONNECT_LOGON_TYPE_NOT_GRANTED", "")?.title)
        assertEquals(R.string.connection_failed, classify("ERRCONNECT_SOMETHING_NEW", "")?.title)
    }

    @Test fun droppedSessions() {
        val error = "ERRCONNECT_CONNECT_TRANSPORT_FAILED"
        assertEquals(R.string.no_answer, classify(error, "")?.title)
        assertEquals(R.string.connection_lost, classify(error, "", connected = true)?.title)
    }

    @Test fun nothingToSay() {
        assertNull(classify("", ""))
        assertNull(classify("ERRCONNECT_CONNECT_CANCELLED", ""))
        assertNull(classify("ERRCONNECT_SUCCESS", "ERRINFO_SUCCESS"))
        assertNull(classify("", "ERRINFO_LOGOFF_BY_USER"))
    }

    @Test fun serverReasons() {
        assertEquals(R.string.idle, classify("", "ERRINFO_IDLE_TIMEOUT")?.message)
        assertEquals(R.string.opened_elsewhere, classify("", "ERRINFO_DISCONNECTED_BY_OTHER_CONNECTION")?.message)
    }

    /** As FreeRDP reports them. */
    @Test fun serverReasonsGivenAsErrors() {
        fun ending(reason: String) = classify(reason, "", connected = true)
        assertNull(ending("ERRINFO_LOGOFF_BY_USER"))
        assertNull(ending("ERRINFO_RPC_INITIATED_DISCONNECT_BY_USER"))
        assertEquals(R.string.idle, ending("ERRINFO_IDLE_TIMEOUT")?.message)
        assertEquals(R.string.sign_in_timeout, ending("ERRINFO_LOGON_TIMEOUT")?.message)
        assertEquals(R.string.opened_elsewhere, ending("ERRINFO_DISCONNECTED_BY_OTHER_CONNECTION")?.message)
        assertEquals(R.string.connection_failed, ending("ERRINFO_SOMETHING_NEW")?.title)
    }

    @Test fun argumentsKeepWidthEven() {
        val args = arguments("r2d2", 2001, 1200, 150).map { it.decodeToString() }
        assertTrue("/v:r2d2" in args)
        assertTrue("/size:2000x1200" in args)
        assertTrue("/scale-desktop:150" in args)
    }
}
