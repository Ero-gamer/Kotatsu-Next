package org.koitharu.kotatsu.settings

import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import androidx.preference.Preference
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.model.isNsfw
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.ui.BasePreferenceFragment
import org.koitharu.kotatsu.core.ui.dialog.buildAlertDialog
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.core.util.ext.printStackTraceDebug
import org.koitharu.kotatsu.core.util.ext.viewLifecycleScope
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import org.koitharu.kotatsu.scrobbling.common.ui.ScrobblerAuthHelper
import org.koitharu.kotatsu.settings.utils.SplitSwitchPreference
import org.koitharu.kotatsu.sync.domain.SyncController
import javax.inject.Inject

@AndroidEntryPoint
class ServicesSettingsFragment :
    BasePreferenceFragment(R.string.services),
    SharedPreferences.OnSharedPreferenceChangeListener {

    @Inject
    lateinit var syncController: SyncController

    @Inject
    lateinit var scrobblerAuthHelper: ScrobblerAuthHelper

    @Inject
    lateinit var sourcesRepository: MangaSourcesRepository

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.pref_services)
        findPreference<SplitSwitchPreference>(AppSettings.KEY_STATS_ENABLED)?.let {
            it.onContainerClickListener = Preference.OnPreferenceClickListener {
                router.openStatistic()
                true
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindSuggestionsSummary()
        bindStatsSummary()
        bindSimilarSummary()
        settings.subscribe(this)
    }

    override fun onDestroyView() {
        settings.unsubscribe(this)
        super.onDestroyView()
    }

    override fun onResume() {
        super.onResume()
        bindScrobblerSummary(AppSettings.KEY_SHIKIMORI, ScrobblerService.SHIKIMORI)
        bindScrobblerSummary(AppSettings.KEY_ANILIST, ScrobblerService.ANILIST)
        bindScrobblerSummary(AppSettings.KEY_MAL, ScrobblerService.MAL)
        bindScrobblerSummary(AppSettings.KEY_KITSU, ScrobblerService.KITSU)
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        when (key) {
            AppSettings.KEY_SUGGESTIONS -> bindSuggestionsSummary()
            AppSettings.KEY_STATS_ENABLED -> bindStatsSummary()
            AppSettings.KEY_SIMILAR_SOURCES -> bindSimilarSummary()
        }
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean = when (preference.key) {
        AppSettings.KEY_SIMILAR_SOURCES -> {
            chooseSimilarSources()
            true
        }

        AppSettings.KEY_SHIKIMORI -> {
            handleScrobblerClick(ScrobblerService.SHIKIMORI)
            true
        }

        AppSettings.KEY_MAL -> {
            handleScrobblerClick(ScrobblerService.MAL)
            true
        }

        AppSettings.KEY_ANILIST -> {
            handleScrobblerClick(ScrobblerService.ANILIST)
            true
        }

        AppSettings.KEY_KITSU -> {
            handleScrobblerClick(ScrobblerService.KITSU)
            true
        }

        else -> super.onPreferenceTreeClick(preference)
    }

    private fun bindScrobblerSummary(
        key: String,
        scrobblerService: ScrobblerService,
    ) {
        val pref = findPreference<Preference>(key) ?: return
        if (!scrobblerAuthHelper.isAuthorized(scrobblerService)) {
            pref.setSummary(R.string.disabled)
            return
        }
        val username = scrobblerAuthHelper.getCachedUser(scrobblerService)?.nickname
        if (username != null) {
            pref.summary = getString(R.string.logged_in_as, username)
        } else {
            pref.setSummary(R.string.loading_)
            viewLifecycleScope.launch {
                pref.summary = withContext(Dispatchers.Default) {
                    runCatching {
                        val user = scrobblerAuthHelper.getUser(scrobblerService)
                        getString(R.string.logged_in_as, user.nickname)
                    }.getOrElse {
                        it.printStackTraceDebug()
                        it.getDisplayMessage(resources)
                    }
                }
            }
        }
    }

    private fun handleScrobblerClick(scrobblerService: ScrobblerService) {
        if (!scrobblerAuthHelper.isAuthorized(scrobblerService)) {
            confirmScrobblerAuth(scrobblerService)
        } else {
            router.openScrobblerSettings(scrobblerService)
        }
    }

    private fun bindSimilarSummary() {
        val count = settings.similarSources.size
        findPreference<Preference>(AppSettings.KEY_SIMILAR_SOURCES)?.summary = if (count == 0) {
            getString(R.string.similar_sources_default)
        } else {
            getString(R.string.similar_sources_summary, count)
        }
    }

    private fun chooseSimilarSources() {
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

    private fun bindSuggestionsSummary() {
        findPreference<Preference>(AppSettings.KEY_SUGGESTIONS)?.setSummary(
            if (settings.isSuggestionsEnabled) R.string.enabled else R.string.disabled,
        )
    }

    private fun bindStatsSummary() {
        findPreference<Preference>(AppSettings.KEY_STATS_ENABLED)?.setSummary(
            if (settings.isStatsEnabled) R.string.enabled else R.string.disabled,
        )
    }

    private fun confirmScrobblerAuth(scrobblerService: ScrobblerService) {
        buildAlertDialog(context ?: return, isCentered = true) {
            setIcon(scrobblerService.iconResId)
            setTitle(scrobblerService.titleResId)
            setMessage(context.getString(R.string.scrobbler_auth_intro, context.getString(scrobblerService.titleResId)))
            setPositiveButton(R.string.sign_in) { _, _ ->
                scrobblerAuthHelper.startAuth(context, scrobblerService).onFailure {
                    Snackbar.make(listView, it.getDisplayMessage(resources), Snackbar.LENGTH_LONG).show()
                }
            }
            setNegativeButton(android.R.string.cancel, null)
        }.show()
    }
}
