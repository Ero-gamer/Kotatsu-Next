package org.koitharu.kotatsu.core.log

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
        AppLog.log(priority, "img.load", if (tag.isEmpty()) message.orEmpty() else "$tag: ${message.orEmpty()}", throwable)
    }
}
