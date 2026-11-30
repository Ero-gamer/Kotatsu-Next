package org.koitharu.kotatsu.core.log

import android.util.Log
import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicInteger

/** Kermit severities map to the numbers of [android.util.Log]: Verbose = 2 ... Assert = 7. */
internal fun Severity.toLevel(): Int = ordinal + Log.VERBOSE

internal fun levelToSeverity(level: Int): Severity = Severity.entries[(level - Log.VERBOSE).coerceIn(0, Severity.entries.lastIndex)]

/** Keeps the lines of this run in memory for the viewer. */
internal class RingWriter(private val store: LogStore) : LogWriter() {

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        store.add(LogEntry(System.currentTimeMillis(), severity.toLevel(), tag, message))
    }
}

/**
 * Turns a line into the file format `MM-dd HH:mm:ss.SSS L/tag [thread] message` (a continuation line of a multi-line
 * message starts with a tab) and hands it to Kermit's rolling file writer, which does the I/O and the rotation.
 * Kermit's own channel blocks the caller when it is full, so lines go through a bounded queue and a worker thread
 * first: a caller never waits, and when the disk cannot keep up the newest lines are dropped (and counted).
 */
internal class FileLineWriter(private val delegate: LogWriter) : LogWriter() {

    private class Item(val severity: Severity, val tag: String, val line: String)

    private val queue = ArrayBlockingQueue<Item>(QUEUE_SIZE)
    private val dropped = AtomicInteger()

    private val dateFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    }

    init {
        Thread {
            try {
                while (true) {
                    val item = queue.take()
                    val lost = dropped.getAndSet(0)
                    if (lost > 0) delegate.log(Severity.Warn, "${stamp()} W/applog [applog-io] $lost lines dropped (disk too slow)", "applog", null)
                    delegate.log(item.severity, item.line, item.tag, null)
                }
            } catch (_: InterruptedException) {
                // process is ending
            }
        }.apply {
            name = "applog-io"
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }.start()
    }

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        val sb = StringBuilder(message.length + 32)
        sb.append(stamp()).append(' ').append(levelLetter(severity.toLevel())).append('/').append(tag).append(' ')
        if (message.indexOf('\n') >= 0) sb.append(message.replace("\n", "\n\t")) else sb.append(message)
        if (!queue.offer(Item(severity, tag, sb.toString()))) dropped.incrementAndGet()
    }

    private fun stamp(): String = dateFormat.get()?.format(Date()).orEmpty()

    private companion object {
        const val QUEUE_SIZE = 4096
    }
}

/** Passes lines on to [delegate] (logcat) only while [enabled] says so: the logcat capture would store them twice. */
internal class MirrorWriter(private val delegate: LogWriter, private val enabled: () -> Boolean) : LogWriter() {

    override fun isLoggable(tag: String, severity: Severity): Boolean = enabled()

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        delegate.log(severity, message, tag, throwable)
    }
}
