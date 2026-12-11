package org.koitharu.kotatsu.core.network

import okhttp3.Interceptor
import okhttp3.Response
import org.koitharu.kotatsu.core.log.AppLog
import org.koitharu.kotatsu.core.log.briefDescription
import org.koitharu.kotatsu.core.log.isExpectedFailure
import java.io.IOException
import java.io.InterruptedIOException

/**
 * Feeds the in-app logger with one line per finished request (after retries). Does nothing, apart from one volatile
 * read, while the logger is stopped. Failures and HTTP errors are kept in normal mode, successes only in full mode.
 */
class HttpLogInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!AppLog.isLoggable(AppLog.WARN)) {
            return chain.proceed(request)
        }
        val start = System.nanoTime()
        try {
            val response = chain.proceed(request)
            val ms = (System.nanoTime() - start) / NANOS_IN_MS
            val code = response.code
            if (code >= 400) {
                AppLog.w(TAG, "${request.method} ${request.url} -> $code ${ms}ms")
            } else {
                AppLog.d(TAG) {
                    val source = if (response.cacheResponse != null && response.networkResponse == null) " (cache)" else ""
                    "${request.method} ${request.url} -> $code ${ms}ms ${response.body.contentLength()}B " +
                        "${response.header("Content-Type").orEmpty()}$source"
                }
            }
            return response
        } catch (e: IOException) {
            // Given up on by whoever asked (a screen left, a list scrolled past): not a failure of the request.
            // A call deadline cancels the call too, but surfaces as a timeout: that one stays in the log.
            if (chain.call().isCanceled() && e !is InterruptedIOException) throw e
            val ms = (System.nanoTime() - start) / NANOS_IN_MS
            if (e.isExpectedFailure()) {
                AppLog.w(TAG, "${request.method} ${request.url} FAILED ${ms}ms: ${e.briefDescription()}")
            } else {
                AppLog.w(TAG, "${request.method} ${request.url} FAILED ${ms}ms", e)
            }
            throw e
        }
    }

    private companion object {

        const val TAG = "http"
        const val NANOS_IN_MS = 1_000_000L
    }
}
