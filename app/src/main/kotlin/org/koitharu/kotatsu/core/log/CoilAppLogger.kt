package org.koitharu.kotatsu.core.log

import coil3.request.NullRequestDataException
import coil3.util.Logger

/**
 * Sends Coil's image-loading messages to [AppLog] (tag `img.load`) while the logger runs. While it is stopped the
 * optional [fallback] (the debug-only DebugLogger) keeps its old behaviour; without one nothing but errors is asked for.
 */
class CoilAppLogger(private val fallback: Logger? = null) : Logger {

    override var minLevel: Logger.Level
        get() = when {
            AppLog.isRunning -> if (AppLog.isLoggable(AppLog.VERBOSE)) Logger.Level.Verbose else Logger.Level.Info
            else -> fallback?.minLevel ?: Logger.Level.Error
        }
        set(value) {
            fallback?.minLevel = value
        }

    override fun log(tag: String, level: Logger.Level, message: String?, throwable: Throwable?) {
        // A view cleared of its image is a request without data: Coil reports it as an error, but it is not one
        if (throwable is NullRequestDataException) return
        if (!AppLog.isRunning) {
            fallback?.log(tag, level, message, throwable)
            return
        }
        if (message == null && throwable == null) return
        val priority = when (level) {
            Logger.Level.Verbose -> AppLog.VERBOSE
            Logger.Level.Debug -> AppLog.DEBUG
            Logger.Level.Info -> AppLog.INFO
            Logger.Level.Warn -> AppLog.WARN
            Logger.Level.Error -> AppLog.ERROR
        }
        val text = if (tag.isEmpty()) message.orEmpty() else "$tag: ${message.orEmpty()}"
        if (throwable != null && throwable.isExpectedFailure()) {
            // The request log already holds the details of a network failure: no second stack trace for it here
            AppLog.log(priority, "img.load", "$text (${throwable.briefDescription()})", null)
        } else {
            AppLog.log(priority, "img.load", text, throwable)
        }
    }
}
