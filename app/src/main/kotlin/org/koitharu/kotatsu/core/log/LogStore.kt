package org.koitharu.kotatsu.core.log

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicLong

/**
 * Bounded in-memory ring of the current run, plus read access to the log files that Kermit's `RollingFileLogWriter`
 * writes ([FILE_NAME].log, [FILE_NAME]-1.log, ...). No thread and no open file of its own.
 */
internal class LogStore(val dir: File) {

    @Volatile
    var capacity: Int = 2000

    val total = AtomicLong(0)

    private val ring = ArrayDeque<LogEntry>()

    fun add(entry: LogEntry) {
        synchronized(ring) {
            ring.addLast(entry)
            while (ring.size > capacity) ring.removeFirst()
        }
        total.incrementAndGet()
    }

    fun snapshot(): List<LogEntry> = synchronized(ring) { ArrayList(ring) }

    /** The log files, oldest first. */
    fun files(): List<File> = (MAX_FILES - 1 downTo 0).map { file(it) }.filter { it.isFile && it.length() > 0 }

    /** The last [limit] entries stored in the files, oldest first. */
    fun readFiles(limit: Int): List<LogEntry> {
        val result = ArrayDeque<LogEntry>()
        for (f in files()) {
            try {
                parseFile(f) { e ->
                    result.addLast(e)
                    if (result.size > limit) result.removeFirst()
                }
            } catch (_: IOException) {
                // a half-written or vanished file: keep what was read
            }
        }
        return ArrayList(result)
    }

    /**
     * Empties the ring and the files. The current file is truncated, not deleted: the writer keeps it open in append
     * mode, so it simply continues at the new end (a deleted file would swallow everything written afterwards).
     */
    fun clear() {
        synchronized(ring) { ring.clear() }
        for (i in 1 until MAX_FILES) file(i).delete()
        try {
            val current = file(0)
            if (current.isFile) RandomAccessFile(current, "rw").use { it.setLength(0) }
        } catch (_: IOException) {
            // nothing more can be done
        }
        total.incrementAndGet()
    }

    private fun parseFile(f: File, sink: (LogEntry) -> Unit) {
        var stamp: String? = null
        var level = 0
        var tag = ""
        val body = StringBuilder()
        fun emit() {
            val s = stamp ?: return
            sink(LogEntry(0L, level, tag, body.toString(), s))
            stamp = null
        }
        f.bufferedReader().useLines { lines ->
            for (line in lines) {
                val m = HEADER.matchEntire(line)
                if (m != null) {
                    emit()
                    stamp = m.groupValues[1]
                    level = letterLevel(m.groupValues[2][0])
                    tag = m.groupValues[3]
                    body.setLength(0)
                    body.append(m.groupValues[4])
                } else if (stamp != null) {
                    body.append('\n').append(if (line.startsWith('\t')) line.substring(1) else line)
                }
            }
        }
        emit()
    }

    private fun file(index: Int) = File(dir, if (index == 0) "$FILE_NAME.log" else "$FILE_NAME-$index.log")

    companion object {

        const val FILE_NAME = "applog"
        const val MAX_FILES = 3

        // 11-29 12:00:00.123 D/tag [thread] message
        private val HEADER = Regex("^(\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d{3}) ([VDIWE])/(\\S+) (.*)$")
    }
}
