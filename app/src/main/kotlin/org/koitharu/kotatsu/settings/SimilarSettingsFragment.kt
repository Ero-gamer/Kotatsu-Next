package org.koitharu.kotatsu.settings

import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import androidx.preference.Preference
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.isNsfw
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.ui.BasePreferenceFragment
import org.koitharu.kotatsu.core.ui.dialog.buildAlertDialog
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import javax.inject.Inject

@AndroidEntryPoint
class SimilarSettingsFragment :
    BasePreferenceFragment(R.string.find_similar),
    SharedPreferences.OnSharedPreferenceChangeListener {

    @Inject
    lateinit var sourcesRepository: MangaSourcesRepository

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
        if (key == AppSettings.KEY_SIMILAR_SOURCES) {
            bindSummary()
        }
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean {
        if (preference.key == AppSettings.KEY_SIMILAR_SOURCES) {
            chooseSources()
            return true
        }
        return super.onPreferenceTreeClick(preference)
    }

    private fun bindSummary() {
        val count = settings.similarSources.size
        findPreference<Preference>(AppSettings.KEY_SIMILAR_SOURCES)?.summary = if (count == 0) {
            getString(R.string.similar_sources_default)
        } else {
            getString(R.string.similar_sources_summary, count)
        }
    }

    private fun chooseSources() {
        val context = context ?: return
        val skipNsfw = settings.isNsfwContentDisabled
        val sources = sourcesRepository.allMangaSources
            .filter { !skipNsfw || !it.isNsfw() }
            .map { it.name to it.getTitle(context) }
            .sortedBy { it.second.lowercase() }
        val selected = settings.similarSources.toMutableSet()
        val checked = BooleanArray(sources.size) { sources[it].first in selected }
        buildAlertDialog(context) {
            setTitle(R.string.similar_sources)
            setMultiChoiceItems(sources.map { it.second }.toTypedArray(), checked) { _, which, isChecked ->
                if (isChecked) selected.add(sources[which].first) else selected.remove(sources[which].first)
            }
            setPositiveButton(android.R.string.ok) { _, _ -> settings.similarSources = selected }
            setNeutralButton(R.string.clear) { _, _ -> settings.similarSources = emptySet() }
            setNegativeButton(android.R.string.cancel, null)
        }.show()
    }
}
