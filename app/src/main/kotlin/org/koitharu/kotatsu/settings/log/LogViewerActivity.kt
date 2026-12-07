package org.koitharu.kotatsu.settings.log

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.log.AppLog
import org.koitharu.kotatsu.core.ui.BaseActivity
import org.koitharu.kotatsu.core.util.ext.consumeAllSystemBarsInsets
import org.koitharu.kotatsu.core.util.ext.systemBarsInsets
import org.koitharu.kotatsu.databinding.ActivityLogViewerBinding

@AndroidEntryPoint
class LogViewerActivity : BaseActivity<ActivityLogViewerBinding>() {

    private val viewModel by viewModels<LogViewerViewModel>()
    private lateinit var adapter: LogLineAdapter
    private var runItem: MenuItem? = null
    private var lastState: LogViewState? = null
    private val saveLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) lifecycleScope.launch { LogShare.save(this@LogViewerActivity, uri) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(ActivityLogViewerBinding.inflate(layoutInflater))
        setDisplayHomeAsUp(isEnabled = true, showUpAsClose = false)
        adapter = LogLineAdapter(this) { copy(it) }
        with(viewBinding.recyclerView) {
            setHasFixedSize(false)
            adapter = this@LogViewerActivity.adapter
            addOnScrollListener(
                object : RecyclerView.OnScrollListener() {
                    override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                        // Scrolling up by hand stops following the newest line
                        if (newState == RecyclerView.SCROLL_STATE_DRAGGING) viewBinding.chipFollow.isChecked = false
                    }
                },
            )
        }
        viewBinding.editSearch.doAfterTextChanged { text ->
            val query = text?.toString().orEmpty()
            viewModel.filter.update { it.copy(query = query) }
        }
        viewBinding.chipLevel.setOnClickListener { showLevelDialog() }
        viewBinding.chipTags.setOnClickListener { showTagsDialog() }
        viewBinding.chipPrevious.setOnCheckedChangeListener { _, checked ->
            viewModel.filter.update { it.copy(previous = checked) }
        }
        viewBinding.chipFollow.setOnCheckedChangeListener { _, checked ->
            if (checked) scrollToEnd()
        }
        updateChips()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect(::render)
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_log_viewer, menu)
        runItem = menu.findItem(R.id.action_run)
        updateRunItem()
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_run -> {
            if (AppLog.isRunning) AppLog.stop() else AppLog.start()
            updateRunItem()
            updateSubtitle()
            true
        }

        R.id.action_share -> {
            lifecycleScope.launch { LogShare.share(this@LogViewerActivity) }
            true
        }

        R.id.action_share_text -> {
            lifecycleScope.launch { LogShare.shareText(this@LogViewerActivity) }
            true
        }

        R.id.action_save -> {
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
            saveLauncher.launch("applog-$stamp.log")
            true
        }

        R.id.action_copy -> {
            val rows = lastState?.rows.orEmpty()
            copy(rows.takeLast(MAX_COPY_ROWS).joinToString("\n") { it.text })
            true
        }

        R.id.action_mark -> {
            AppLog.mark()
            Toast.makeText(this, R.string.log_marked, Toast.LENGTH_SHORT).show()
            true
        }

        R.id.action_clear -> {
            lifecycleScope.launch {
                viewModel.clearLogs()
                Toast.makeText(this@LogViewerActivity, R.string.log_cleared, Toast.LENGTH_SHORT).show()
            }
            true
        }

        else -> super.onOptionsItemSelected(item)
    }

    override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
        val barsInsets = insets.systemBarsInsets
        viewBinding.recyclerView.updatePadding(
            left = barsInsets.left,
            right = barsInsets.right,
            bottom = barsInsets.bottom,
        )
        viewBinding.appbar.updatePadding(
            left = barsInsets.left,
            right = barsInsets.right,
            top = barsInsets.top,
        )
        return insets.consumeAllSystemBarsInsets()
    }

    private fun render(state: LogViewState) {
        lastState = state
        adapter.rows = state.rows
        updateSubtitle()
        updateRunItem()
        if (viewBinding.chipFollow.isChecked && !viewModel.filter.value.previous) scrollToEnd()
    }

    private fun scrollToEnd() {
        val last = adapter.itemCount - 1
        if (last >= 0) viewBinding.recyclerView.scrollToPosition(last)
    }

    private fun updateSubtitle() {
        val state = getString(if (AppLog.isRunning) R.string.log_state_running else R.string.log_state_stopped)
        supportActionBar?.subtitle = getString(R.string.log_stats, state, lastState?.rows?.size ?: 0)
    }

    private fun updateRunItem() {
        runItem?.setTitle(if (AppLog.isRunning) R.string.log_pause else R.string.log_start)
    }

    private fun updateChips() {
        val f = viewModel.filter.value
        viewBinding.chipLevel.text = getString(R.string.log_level, LEVEL_NAMES[(f.minLevel - 2).coerceIn(0, LEVEL_NAMES.lastIndex)])
        viewBinding.chipTags.text = if (f.tags.isEmpty()) {
            getString(R.string.log_tags)
        } else {
            getString(R.string.log_tags_selected, f.tags.size)
        }
    }

    private fun showLevelDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.log_level_title)
            .setSingleChoiceItems(LEVEL_NAMES, (viewModel.filter.value.minLevel - 2).coerceIn(0, LEVEL_NAMES.lastIndex)) { dialog, which ->
                viewModel.filter.update { it.copy(minLevel = which + 2) }
                updateChips()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showTagsDialog() {
        val tags = lastState?.tags.orEmpty()
        if (tags.isEmpty()) return
        val selected = viewModel.filter.value.tags
        val checked = BooleanArray(tags.size) { tags[it] in selected }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.log_tags)
            .setMultiChoiceItems(tags.toTypedArray(), checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val result = tags.filterIndexedTo(HashSet<String>()) { index, _ -> checked[index] }
                viewModel.filter.update { it.copy(tags = result) }
                updateChips()
            }
            .setNeutralButton(R.string.clear) { _, _ ->
                viewModel.filter.update { it.copy(tags = emptySet()) }
                updateChips()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun copy(text: String) {
        if (text.length > MAX_CLIPBOARD_CHARS) {
            Toast.makeText(this, R.string.log_copy_too_large, Toast.LENGTH_SHORT).show()
            lifecycleScope.launch { LogShare.share(this@LogViewerActivity) }
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.log_viewer), text))
        Toast.makeText(this, R.string.log_copied, Toast.LENGTH_SHORT).show()
    }

    private companion object {

        const val MAX_COPY_ROWS = 3000

        // Binder shares a 1 MiB buffer across transactions; leave room for parcel overhead and other calls.
        const val MAX_CLIPBOARD_CHARS = 128 * 1024
        val LEVEL_NAMES = arrayOf("V verbose", "D debug", "I info", "W warning", "E error")
    }
}
