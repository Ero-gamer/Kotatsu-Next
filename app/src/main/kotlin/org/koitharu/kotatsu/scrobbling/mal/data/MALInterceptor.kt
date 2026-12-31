package org.koitharu.kotatsu.scrobbling.mal.data

import okhttp3.Interceptor
import okhttp3.Response
import okio.IOException
import org.json.JSONObject
import org.koitharu.kotatsu.core.network.CommonHeaders
import org.koitharu.kotatsu.parsers.exception.TooManyRequestExceptions
import org.koitharu.kotatsu.parsers.util.mimeType
import org.koitharu.kotatsu.parsers.util.parseHtml
import org.koitharu.kotatsu.scrobbling.common.data.ScrobblerStorage
import org.koitharu.kotatsu.scrobbling.common.domain.ScrobblerAuthRequiredException
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import java.net.HttpURLConnection
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

private const val JSON = "application/json"
private const val HTML = "text/html"
private const val HTTP_TOO_MANY_REQUESTS = 429
private const val MAX_ERROR_BODY = 4096L

class MALInterceptor(private val storage: ScrobblerStorage) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val sourceRequest = chain.request()
        val request = sourceRequest.newBuilder()
        request.header(CommonHeaders.ACCEPT, JSON)
        val isAuthRequest = sourceRequest.url.pathSegments.any { it.startsWith("oauth") }
        if (!isAuthRequest) {
            storage.accessToken?.let {
                request.header(CommonHeaders.AUTHORIZATION, "Bearer $it")
            }
        }
        val response = chain.proceed(request.build())
        if (!isAuthRequest && response.code == HttpURLConnection.HTTP_UNAUTHORIZED) {
            response.close()
            throw ScrobblerAuthRequiredException(ScrobblerService.MAL)
        }
        if (response.code == HTTP_TOO_MANY_REQUESTS || response.code == HttpURLConnection.HTTP_UNAVAILABLE) {
            val retryAfter = response.header(CommonHeaders.RETRY_AFTER)?.let(::parseRetryAfter) ?: 0L
            val url = response.request.url.toString()
            response.close()
            throw TooManyRequestExceptions(url = url, retryAfter = retryAfter)
        }
        if (response.mimeType == HTML) {
            throw IOException(response.parseHtml().title())
        }
        if (!response.isSuccessful && !response.isRedirect) {
            val bodyText = runCatching { response.peekBody(MAX_ERROR_BODY).string() }.getOrDefault("")
            val code = response.code
            val message = response.message
            response.close()
            throw IOException(formatErrorMessage(code, message, bodyText))
        }
        return response
    }

    private fun formatErrorMessage(code: Int, message: String, bodyText: String): String {
        val parsed = runCatching {
            val json = JSONObject(bodyText)
            json.optString("message").ifBlank { json.optString("error") }
        }.getOrDefault("")
        return if (parsed.isNotBlank()) "MAL API error ($code): $parsed" else "$code $message".trim()
    }

    // Delay in milliseconds; the header is either seconds or an HTTP date
    private fun parseRetryAfter(value: String): Long = runCatching {
        value.toLongOrNull()?.let { TimeUnit.SECONDS.toMillis(it) }
            ?: (
                ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() -
                    System.currentTimeMillis()
                ).coerceAtLeast(0L)
    }.getOrDefault(0L)
}
