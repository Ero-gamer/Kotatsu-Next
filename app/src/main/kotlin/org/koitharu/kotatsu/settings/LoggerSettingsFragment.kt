package org.koitharu.kotatsu.settings

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.Preference
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.log.AppLog
import org.koitharu.kotatsu.core.ui.BasePreferenceFragment
import org.koitharu.kotatsu.settings.log.LogShare
import org.koitharu.kotatsu.settings.log.LogViewerActivity

/**
 * Controls for the in-app logger. Its own preferences file ([AppLog.PREFS_NAME]) keeps the options out of the app
 * settings and of backups; whether it runs is deliberately not stored at all (it is off after every app start).
 */
@AndroidEntryPoint
class LoggerSettingsFragment : BasePreferenceFragment(R.string.logger) {

    override val usesAppSettingsStore: Boolean
        get() = false

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceManager.setSharedPreferencesName(AppLog.PREFS_NAME)
        addPreferencesFromResource(R.xml.pref_logger)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // The logger can pause itself (auto-pause) or change mode while this screen is open
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    updateRunPreference()
                    delay(RUN_POLL_MS)
                }
            }
        }
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean = when (preference.key) {
        KEY_RUN -> {
            if (AppLog.isRunning) AppLog.stop() else AppLog.start()
            updateRunPreference()
            true
        }

        KEY_OPEN -> {
            startActivity(Intent(preference.context, LogViewerActivity::class.java))
            true
        }

        KEY_SHARE -> {
            val context = preference.context
            viewLifecycleOwner.lifecycleScope.launch { LogShare.share(context) }
            true
        }

        KEY_CLEAR -> {
            val context = preference.context
            viewLifecycleOwner.lifecycleScope.launch {
                withContext(Dispatchers.IO) { AppLog.clear() }
                Toast.makeText(context, R.string.log_cleared, Toast.LENGTH_SHORT).show()
            }
            true
        }

        else -> super.onPreferenceTreeClick(preference)
    }

    private fun updateRunPreference() {
        val pref = findPreference<Preference>(KEY_RUN) ?: return
        if (AppLog.isRunning) {
            pref.setTitle(R.string.log_pause)
            val mode = getString(if (AppLog.isFullMode) R.string.log_mode_full_short else R.string.log_mode_normal_short)
            pref.summary = getString(R.string.log_status_running, mode)
        } else {
            pref.setTitle(R.string.log_start)
            pref.setSummary(R.string.log_status_stopped)
        }
    }

    private companion object {

        const val RUN_POLL_MS = 1000L
        const val KEY_RUN = "log_run"
        const val KEY_OPEN = "log_open"
        const val KEY_SHARE = "log_share"
        const val KEY_CLEAR = "log_clear"
    }
}
