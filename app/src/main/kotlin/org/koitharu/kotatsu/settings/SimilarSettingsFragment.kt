package org.koitharu.kotatsu.settings

import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import androidx.preference.Preference
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.ui.BasePreferenceFragment

@AndroidEntryPoint
class SimilarSettingsFragment :
    BasePreferenceFragment(R.string.find_similar),
    SharedPreferences.OnSharedPreferenceChangeListener {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.pref_similar)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindSummary()
        settings.subscribe(this)
    }

    override fun onDestroyView() {
        settings.unsubscribe(this)
        super.onDestroyView()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        if (key == AppSettings.KEY_SIMILAR_EXCLUDED) {
            bindSummary()
        }
    }

    private fun bindSummary() {
        val count = settings.similarExcludedSources.size
        findPreference<Preference>(AppSettings.KEY_SIMILAR_SOURCES)?.summary = if (count == 0) {
            getString(R.string.similar_sources_default)
        } else {
            getString(R.string.similar_sources_summary, count)
        }
    }
}
