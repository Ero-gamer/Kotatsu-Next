package org.koitharu.kotatsu.core.log

/** Masks credentials before a line is stored: logs get shared, so a secret must never reach the buffer. */
internal object LogRedactor {

    private val HEADER_LINE = Regex("(?i)\\b((?:set-)?cookie|(?:proxy-)?authorization)(\\s*[:=]\\s*)[^\\r\\n]+")

    // Also mask a quoted value cut off before its closing quote.
    private val SECRET_PAIR = Regex(
        """(?i)(?<![A-Za-z0-9])(access_token|refresh_token|auth_token|csrf_token|user_token|token|api[_-]?key|password|passwd|secret|cf_clearance|sessionid|session|sig|signature|proxy-authorization|authorization|set-cookie|cookie)(["']?\s*[:=]\s*)""" +
            """("(?:\\.|[^"\\\r\n])*+"|'(?:\\.|[^'\\\r\n])*+'|["'][^\r\n]*|[^\s&;,"']+)""",
    )

    // user:password@ in a URL (HTTP Basic credentials)
    private val URL_USERINFO = Regex("""(?i)\b([a-z][a-z0-9+.-]*://)[^/\s@?#]+@""")

    // Signed image urls and the like: a hundred characters in a row of this alphabet is a token, not a word
    private const val LONG_TOKEN_MIN = 96
    private val LONG_TOKEN = Regex("[A-Za-z0-9_-]{$LONG_TOKEN_MIN,}")

    fun redact(text: String): String {
        if (text.length < 6 || (text.indexOf('=') < 0 && text.indexOf(':') < 0)) return text
        val noUserInfo = if (text.indexOf('@') >= 0) URL_USERINFO.replace(text, "\$1***@") else text
        val masked = SECRET_PAIR.replace(HEADER_LINE.replace(noUserInfo, "\$1\$2***")) { match ->
            val (key, separator, value) = match.destructured
            val quote = value.first().takeIf { it == '"' || it == '\'' }
            if (quote == null) "$key$separator***" else "$key$separator$quote***$quote"
        }
        return if (masked.length >= LONG_TOKEN_MIN) {
            LONG_TOKEN.replace(masked) { it.value.take(LONG_TOKEN_KEEP) + "…" }
        } else {
            masked
        }
    }

    private const val LONG_TOKEN_KEEP = 12
}
