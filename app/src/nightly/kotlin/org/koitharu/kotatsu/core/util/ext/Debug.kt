package org.koitharu.kotatsu.core.util.ext

import org.koitharu.kotatsu.core.log.AppLog

/** Silent unless the in-app logger is running (Debug settings), then the exception lands in its log. */
fun Throwable.printStackTraceDebug() {
    if (AppLog.isRunning) AppLog.w("trace", "caught: $this", this)
}

fun assertNotInMainThread() = Unit
