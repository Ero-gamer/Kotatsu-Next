package org.koitharu.kotatsu.core.log

import coil3.network.HttpException
import org.jsoup.HttpStatusException
import org.koitharu.kotatsu.core.exceptions.CloudFlareProtectedException
import java.io.InterruptedIOException
import java.net.SocketException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

private const val MAX_CAUSE_DEPTH = 6
private const val BRIEF_MESSAGE_LIMIT = 200

/**
 * Failures that are the normal weather of a network (a dead host, a timeout, an HTTP error, a blocked site): one line
 * says everything, and a stack trace of them only makes the log longer.
 */
internal fun Throwable.isExpectedFailure(): Boolean {
    var current: Throwable? = this
    var depth = 0
    while (current != null && depth++ < MAX_CAUSE_DEPTH) {
        if (current is UnknownHostException ||
            current is SocketException ||
            current is SSLException ||
            current is InterruptedIOException ||
            current is HttpStatusException ||
            current is CloudFlareProtectedException ||
            current is HttpException ||
            (current is NoSuchElementException && current.message == "No favicons found")
        ) {
            return true
        }
        current = current.cause?.takeIf { it !== current }
    }
    return false
}

internal fun Throwable.briefDescription(): String = "${javaClass.simpleName}: ${message.orEmpty().take(BRIEF_MESSAGE_LIMIT)}"
