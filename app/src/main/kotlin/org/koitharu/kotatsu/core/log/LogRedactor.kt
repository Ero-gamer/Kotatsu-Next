package org.koitharu.kotatsu.core.log

/** Masks credentials before a line is stored: logs get shared, so a secret must never reach the buffer. */
internal object LogRedactor {

    private val HEADER_LINE = Regex("(?i)\\b((?:set-)?cookie|(?:proxy-)?authorization)(\\s*[:=]\\s*)[^\\r\\n]+")
    private val SECRET_PAIR = Regex(
        "(?i)\\b(access_token|refresh_token|token|api[_-]?key|password|passwd|secret|cf_clearance|sessionid|session|sig|signature)" +
            "(\"?\\s*[:=]\\s*\"?)[^\\s&;,\"']+",
    )

    fun redact(text: String): String {
        if (text.length < 6 || (text.indexOf('=') < 0 && text.indexOf(':') < 0)) return text
        return SECRET_PAIR.replace(HEADER_LINE.replace(text, "\$1\$2***"), "\$1\$2***")
    }
}
