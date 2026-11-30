package org.koitharu.kotatsu.reader.ui.config

import android.view.View
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.reader.ui.ReaderViewModel

/**
 * Border crop of the manga being read, for the reading style in use (Pages or Webtoon).
 *
 * One dialog says what it applies to, what the global setting is right now, and lets the manga follow it, always
 * crop or never crop. The global setting itself is one tap away.
 */
object CropMenu {

    private const val FOLLOW_GLOBAL = 0
    private const val ALWAYS = 1
    private const val NEVER = 2

    fun show(anchor: View, viewModel: ReaderViewModel) {
        val context = anchor.context
        val global = context.getString(if (viewModel.isCropGloballyEnabled()) R.string.enabled else R.string.disabled)
        val labels = arrayOf(
            context.getString(R.string.crop_follow_global, global),
            context.getString(R.string.crop_always),
            context.getString(R.string.crop_never),
        )
        val checked = when (viewModel.getCropOverride()) {
            null -> FOLLOW_GLOBAL
            true -> ALWAYS
            false -> NEVER
        }
        val scope = if (viewModel.isWebtoonReading()) R.string.crop_scope_webtoon else R.string.crop_scope_pages
        MaterialAlertDialogBuilder(context)
            .setTitle("${context.getString(R.string.crop_borders)}\n${context.getString(scope)}")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                viewModel.setCropOverride(
                    when (which) {
                        ALWAYS -> true
                        NEVER -> false
                        else -> null
                    },
                )
                dialog.dismiss()
            }
            .setNeutralButton(R.string.crop_global_settings) { _, _ -> AppRouter.from(anchor)?.openReaderSettings() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
