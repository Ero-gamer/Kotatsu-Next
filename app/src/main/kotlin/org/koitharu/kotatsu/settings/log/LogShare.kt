package org.koitharu.kotatsu.settings.log

import android.content.Context
import android.widget.Toast
import androidx.core.app.ShareCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.BuildConfig
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.log.AppLog
import java.io.IOException

/** Zips the log files and opens the share sheet. */
object LogShare {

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
