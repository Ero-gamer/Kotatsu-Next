package org.koitharu.kotatsu.core.log

import android.os.Handler
import android.os.Looper

/**
 * Full mode only: pings the main thread every few seconds and logs its stack when it does not answer in time
 * (a frozen or janky UI). Cost: one tiny posted message per [PERIOD_MS] while running.
 */
internal class MainThreadWatchdog : Thread("applog-watchdog") {

    @Volatile
    private var cancelled = false

    @Volatile
    private var answered = true

    init {
        isDaemon = true
        priority = Thread.MIN_PRIORITY
    }

    fun cancel() {
        cancelled = true
        interrupt()
    }

    override fun run() {
        val handler = Handler(Looper.getMainLooper())
        val main = Looper.getMainLooper().thread
        try {
            while (!cancelled) {
                answered = false
                handler.post { answered = true }
                Thread.sleep(BLOCK_MS)
                if (!answered && !cancelled) {
                    val started = System.currentTimeMillis() - BLOCK_MS
                    val stack = main.stackTrace.take(MAX_FRAMES).joinToString("\n") { "  at $it" }
                    AppLog.w("watchdog", "main thread blocked > $BLOCK_MS ms, now in:\n$stack")
                    while (!answered && !cancelled) Thread.sleep(250)
                    AppLog.w("watchdog", "main thread free after ${System.currentTimeMillis() - started} ms")
                }
                Thread.sleep(PERIOD_MS)
            }
        } catch (_: InterruptedException) {
            // stopped
        }
    }

    private companion object {
        const val BLOCK_MS = 2000L
        const val PERIOD_MS = 1500L
        const val MAX_FRAMES = 25
    }
}
