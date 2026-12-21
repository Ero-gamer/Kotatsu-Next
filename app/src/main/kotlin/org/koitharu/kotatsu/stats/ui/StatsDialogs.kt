package org.koitharu.kotatsu.stats.ui

import android.content.Context
import androidx.annotation.UiContext
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.dialog.buildAlertDialog

fun showClearStatsDialog(@UiContext context: Context, onConfirm: () -> Unit) {
    buildAlertDialog(context, isCentered = true) {
        setMessage(R.string.clear_stats_confirm)
        setTitle(R.string.clear_stats)
        setIcon(R.drawable.ic_delete_all)
        setNegativeButton(android.R.string.cancel, null)
        setPositiveButton(R.string.clear) { _, _ -> onConfirm() }
    }.show()
}
