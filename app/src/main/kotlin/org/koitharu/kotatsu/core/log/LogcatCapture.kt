package org.koitharu.kotatsu.core.log

import android.os.Process
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Reads this app's own logcat (allowed without root or adb) and feeds it to [sink] as (level, tag, "[tid] text").
 * Runs only in full capture mode.
 */
internal class LogcatCapture(
    private val sink: (level: Int, tag: String, message: String) -> Unit,
    private val onActive: (LogcatCapture, Boolean) -> Unit,
) : Thread("applog-logcat") {

    @Volatile
    private var process: java.lang.Process? = null

    @Volatile
    private var stopped = false

    // Only what is logged from now on: older lines are already in the log, and replaying them would duplicate them
    private val startStamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())

    init {
        isDaemon = true
        priority = Thread.MIN_PRIORITY
    }

    override fun run() {
        try {
            val p = ProcessBuilder("logcat", "-v", "threadtime", "--pid=${Process.myPid()}", "-T", startStamp)
                .redirectErrorStream(true)
                .start()
            process = p
            if (stopped) return
            onActive(this, true)
            p.inputStream.bufferedReader().use { reader ->
                while (!stopped) {
                    val line = reader.readLine() ?: break
                    parse(line)?.let { sink(it.level, it.tag, it.msg) }
                }
            }
        } catch (e: Exception) {
            if (!stopped) {
                sink(5, "applog", "[$name] logcat capture ended: $e")
            }
        } finally {
            onActive(this, false)
            process?.destroy()
        }
    }

    fun cancel() {
        stopped = true
        process?.destroy()
        interrupt()
    }

    private fun parse(line: String): LogEntry? {
        if (line.isEmpty() || line.startsWith("---")) return null
        val m = LINE.matchEntire(line) ?: return null
        return LogEntry(
            time = System.currentTimeMillis(),
            level = letterLevel(m.groupValues[2][0]),
            tag = m.groupValues[3].replace(' ', '_'),
            msg = "[${m.groupValues[1]}] " + LogRedactor.redact(m.groupValues[4]),
        )
    }

    private companion object {

        // 11-29 12:00:00.123  1234  5678 D Tag     : message
        val LINE = Regex("^\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d{3}\\s+\\d+\\s+(\\d+)\\s+([VDIWEFA])\\s+(.+?)\\s*: (.*)$")
    }
}
