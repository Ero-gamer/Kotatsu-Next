package org.koitharu.kotatsu.core.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import org.acra.config.CoreConfiguration
import org.acra.data.CrashReportData
import org.acra.sender.ReportSender
import org.acra.sender.ReportSenderFactory
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.log.LogStore
import java.io.File
import java.io.RandomAccessFile

/**
 * The crash dialog's only action: puts the crash report and the tail of the saved logs on the clipboard, so the
 * user can paste it where the developers asked for it. Runs in ACRA's own process, where [org.koitharu.kotatsu.core.log.AppLog]
 * is not attached, so the log files are read straight from disk.
 */
class ClipboardReportSender : ReportSender {

    override fun send(context: Context, errorContent: CrashReportData) {
        val copied = runCatching {
            val text = buildString {
                append(runCatching { errorContent.toJSON() }.getOrElse { errorContent.toString() })
                append("\n\n===== logs =====\n")
                append(readLogs(context))
            }
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(CLIP_LABEL, text))
        }.isSuccess
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, if (copied) R.string.crash_copied else R.string.crash_copy_failed, Toast.LENGTH_LONG).show()
        }
    }

    /** The newest [MAX_LOG_BYTES] of the log files (the clipboard cannot carry much more), oldest line first. */
    private fun readLogs(context: Context): String {
        val files = LogStore(File(context.filesDir, "logs")).files()
        if (files.isEmpty()) return "(no logs saved: turn the logger on in Settings > About > Logger)"
        val chunks = ArrayDeque<String>()
        var left = MAX_LOG_BYTES
        for (file in files.asReversed()) {
            if (left <= 0) break
            runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    val length = raf.length()
                    val take = minOf(length, left)
                    val buffer = ByteArray(take.toInt())
                    raf.seek(length - take)
                    raf.readFully(buffer)
                    chunks.addFirst(String(buffer, Charsets.UTF_8))
                    left -= take
                }
            }
        }
        return chunks.joinToString("\n")
    }

    private companion object {
        const val CLIP_LABEL = "Kotatsu crash report"
        const val MAX_LOG_BYTES = 250_000L
    }
}

class ClipboardReportSenderFactory : ReportSenderFactory {

    override fun create(context: Context, config: CoreConfiguration): ReportSender = ClipboardReportSender()

    override fun enabled(config: CoreConfiguration): Boolean = true
}
