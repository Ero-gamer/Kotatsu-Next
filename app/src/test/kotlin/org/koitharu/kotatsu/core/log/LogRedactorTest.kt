package org.koitharu.kotatsu.core.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogRedactorTest {

    @Test
    fun masksTokenPair() {
        val out = LogRedactor.redact("GET /api?token=abc123&page=2")
        assertFalse(out.contains("abc123"))
        assertEquals(true, out.contains("page=2"))
    }

    @Test
    fun masksCompleteCredentialKeysInQueries() {
        assertEquals(
            "?auth_token=***&csrf_token=***&user_token=***&access_token=***&token=***&other_user_token=***&client_secret=***&x_api_key=***",
            LogRedactor.redact("?auth_token=a&csrf_token=b&user_token=c&access_token=d&token=e&other_user_token=f&client_secret=g&x_api_key=h"),
        )
    }

    @Test
    fun masksQuotedValuesIncludingWhitespaceAndEscapedQuotes() {
        assertEquals(
            """{"auth_token": "***", 'csrf_token': '***', "page": 2}""",
            LogRedactor.redact("""{"auth_token": "a \"quoted\" value", 'csrf_token': 'a \'quoted\' value', "page": 2}"""),
        )
    }

    @Test
    fun masksUnterminatedQuotedValues() {
        val out = LogRedactor.redact("token=\"secret with spaces\nnext line")
        assertFalse(out.contains("secret with spaces"))
        assertEquals("next line", out.substringAfter('\n'))
    }

    @Test
    fun masksCookieAndAuthorizationHeaders() {
        val out = LogRedactor.redact("Cookie: sid=zzz; a=b\nAuthorization: Bearer qqq")
        assertFalse(out.contains("zzz"))
        assertFalse(out.contains("qqq"))
    }

    @Test
    fun masksUrlUserInfo() {
        val out = LogRedactor.redact("GET https://bob:hunter2@example.org/page/1.jpg failed")
        assertFalse(out.contains("hunter2"))
        assertFalse(out.contains("bob"))
        assertTrue(out.contains("example.org/page/1.jpg"))
    }

    @Test
    fun leavesPlainTextAlone() {
        assertEquals("page 3 of 12 loaded", LogRedactor.redact("page 3 of 12 loaded"))
    }
}
