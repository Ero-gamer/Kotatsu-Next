package org.koitharu.kotatsu.core.util.ext

import android.os.Looper
import org.koitharu.kotatsu.core.log.AppLog

fun Throwable.printStackTraceDebug() {
    if (AppLog.isRunning) AppLog.w("trace", "caught: $this", this) else printStackTrace()
}

fun assertNotInMainThread() = check(Looper.myLooper() != Looper.getMainLooper()) {
    "Calling this from the main thread is prohibited"
}
