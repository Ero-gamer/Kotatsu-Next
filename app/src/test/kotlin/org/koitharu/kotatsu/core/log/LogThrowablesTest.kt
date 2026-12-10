package org.koitharu.kotatsu.core.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class LogThrowablesTest {

    @Test
    fun networkFailuresAreExpected() {
        assertTrue(UnknownHostException("no.such.host").isExpectedFailure())
        assertTrue(SocketTimeoutException("timeout").isExpectedFailure())
    }

    @Test
    fun wrappedNetworkFailureIsExpected() {
        assertTrue(IOException("wrapper", UnknownHostException("no.such.host")).isExpectedFailure())
    }

    @Test
    fun otherFailuresKeepTheirStackTrace() {
        assertFalse(IllegalStateException("bug").isExpectedFailure())
        assertFalse(IOException("disk full").isExpectedFailure())
    }

    @Test
    fun emptyFaviconResultIsExpected() {
        assertTrue(NoSuchElementException("No favicons found").isExpectedFailure())
        assertFalse(NoSuchElementException("something else").isExpectedFailure())
    }

    @Test
    fun briefDescriptionNamesTheTypeAndMessage() {
        assertEquals("UnknownHostException: a.b", UnknownHostException("a.b").briefDescription())
    }
}
