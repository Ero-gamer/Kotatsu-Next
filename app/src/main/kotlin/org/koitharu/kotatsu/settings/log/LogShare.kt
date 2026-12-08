package org.koitharu.kotatsu.settings.log

import android.content.Context
import android.widget.Toast
import androidx.core.app.ShareCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.BuildConfig
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.log.AppLog
import java.io.IOException

/** Shares the logs as a zip or as one plain `.log` file, and saves the combined log to a chosen location. */
object LogShare {

    /** Writes the combined log into [uri] (a document chosen by the user). */
    suspend fun save(context: Context, uri: android.net.Uri) {
        // true = saved, false = no logs, null = write error
        var ok: Boolean? = null
        var denied = false
        var completed = false
        try {
            ok = withContext(Dispatchers.IO) {
                try {
                    val written = context.contentResolver.openOutputStream(uri, "wt")?.buffered()?.use {
                        AppLog.writeCombined(it)
                    }
                    // Recorded here so a cancellation before the result reaches Main cannot delete a finished export.
                    if (written == true) completed = true
                    written
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    denied = true
                    null
                }
            }
        } finally {
            // Nothing was written (or the screen went away mid-write): do not leave an empty or partial document
            // behind. A denied write is not ours to clean up: the document was not ours to touch.
            if (!completed && !denied) {
                withContext(NonCancellable + Dispatchers.IO) {
                    try {
                        android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        Toast.makeText(
            context,
            when (ok) {
                true -> R.string.log_saved
                false -> R.string.log_nothing_to_share
                null -> R.string.log_export_failed
            },
            Toast.LENGTH_SHORT,
        ).show()
    }

    suspend fun shareText(context: Context) {
        var failed = false
        val file = withContext(Dispatchers.IO) {
            try {
                AppLog.exportText(context)
            } catch (_: IOException) {
                failed = true
                null
            }
        }
        if (file == null) {
            val msg = if (failed) R.string.log_export_failed else R.string.log_nothing_to_share
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", file)
        ShareCompat.IntentBuilder(context)
            .setType("text/plain")
            .addStream(uri)
            .setChooserTitle(R.string.log_share_text)
            .startChooser()
    }

    suspend fun share(context: Context) {
        val zip = withContext(Dispatchers.IO) {
            try {
                AppLog.exportZip(context)
            } catch (_: IOException) {
                null
            }
        }
        if (zip == null) {
            Toast.makeText(context, R.string.log_nothing_to_share, Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", zip)
        ShareCompat.IntentBuilder(context)
            .setType("application/zip")
            .addStream(uri)
            .setChooserTitle(R.string.log_share)
            .startChooser()
    }
}
