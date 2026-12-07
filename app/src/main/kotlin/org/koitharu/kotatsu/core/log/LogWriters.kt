package org.koitharu.kotatsu.core.log

import android.util.Log
import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.FutureTask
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

/** A bounded queue keeps disk writes and rotation off the caller's thread. */
internal class FileLineWriter(
    private val store: LogStore,
    private val rollOnSize: Long,
) : LogWriter() {

    private sealed interface Command {
        class Line(val text: String) : Command
        class Clear(val completion: FutureTask<Unit>) : Command
        class Barrier(val completion: FutureTask<Unit>) : Command
    }

    private val queue = ArrayBlockingQueue<Command>(QUEUE_SIZE)
    private val dropped = AtomicInteger()
    private val dateFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    }

    init {
        Thread(::writeLoop).apply {
            name = "applog-io"
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }.start()
    }

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        val sb = StringBuilder(message.length + 32)
        sb.append(stamp()).append(' ').append(levelLetter(severity.toLevel())).append('/').append(tag).append(' ')
        if (message.indexOf('\n') >= 0 || message.indexOf('\r') >= 0) {
            // A lone CR also ends a line for the reader: a crafted message must not forge an entry
            sb.append(message.replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\n\t"))
        } else {
            sb.append(message)
        }
        if (!queue.offer(Command.Line(sb.toString()))) dropped.incrementAndGet()
    }

    /** Called with dispatch locked, after any earlier clear has completed. */
    fun enqueueClear(): FutureTask<Unit> {
        // A barrier dropped with the queue must still complete, or its waiter blocks until its timeout
        val discarded = ArrayList<Command>()
        queue.drainTo(discarded)
        discarded.forEach { if (it is Command.Barrier) it.completion.run() }
        dropped.set(0)
        val completion = FutureTask<Unit> { store.clearFiles() }
        queue.add(Command.Clear(completion))
        return completion
    }

    /** Completes once every line queued before this call has been written; null when the queue is full. */
    fun enqueueBarrier(): FutureTask<Unit>? {
        val completion = FutureTask<Unit> { }
        return if (queue.offer(Command.Barrier(completion))) completion else null
    }

    private fun writeLoop() {
        val current = store.file(0)
        var output: FileOutputStream? = null
        var size = current.length()
        fun closeOutput() {
            try {
                output?.close()
            } catch (_: IOException) {
                // File access may have been lost.
            }
            output = null
        }
        fun append(line: String) {
            if (size > rollOnSize) {
                closeOutput()
                store.file(LogStore.MAX_FILES - 1).delete()
                for (i in LogStore.MAX_FILES - 2 downTo 0) {
                    val file = store.file(i)
                    if (file.exists() && !file.renameTo(store.file(i + 1))) throw IOException("Could not rotate $file")
                }
                size = current.length()
            }
            val stream = output ?: FileOutputStream(current, true).also { output = it }
            val bytes = (line + '\n').toByteArray()
            stream.write(bytes)
            size += bytes.size
        }
        try {
            while (true) {
                when (val command = queue.take()) {
                    is Command.Clear -> {
                        closeOutput()
                        command.completion.run()
                        size = current.length()
                    }

                    is Command.Barrier -> command.completion.run()

                    is Command.Line -> try {
                        val lost = dropped.getAndSet(0)
                        if (lost > 0) append("${stamp()} W/applog [applog-io] $lost lines dropped (disk too slow)")
                        append(command.text)
                    } catch (_: IOException) {
                        closeOutput()
                        size = current.length()
                    }
                }
            }
        } catch (_: InterruptedException) {
            // Process is ending.
        } finally {
            closeOutput()
        }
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
