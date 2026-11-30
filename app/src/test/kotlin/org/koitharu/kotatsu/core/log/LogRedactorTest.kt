package org.koitharu.kotatsu.core.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LogRedactorTest {

    @Test
    fun masksTokenPair() {
        val out = LogRedactor.redact("GET /api?token=abc123&page=2")
        assertFalse(out.contains("abc123"))
        assertEquals(true, out.contains("page=2"))
    }

    @Test
    fun masksCookieAndAuthorizationHeaders() {
        val out = LogRedactor.redact("Cookie: sid=zzz; a=b\nAuthorization: Bearer qqq")
        assertFalse(out.contains("zzz"))
        assertFalse(out.contains("qqq"))
    }

    @Test
    fun leavesPlainTextAlone() {
        assertEquals("page 3 of 12 loaded", LogRedactor.redact("page 3 of 12 loaded"))
    }
}
