package org.koitharu.kotatsu.settings

import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.lifecycle.lifecycleScope
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import com.davemorrissey.labs.subscaleview.ImageDownscaler
import com.davemorrissey.labs.subscaleview.ImageScaler
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.model.ReaderHideThreshold
import org.koitharu.kotatsu.core.model.ReaderTint
import org.koitharu.kotatsu.core.model.ZoomMode
import org.koitharu.kotatsu.core.model.ZoomStart
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.EInkFlashColor
import org.koitharu.kotatsu.core.prefs.ReaderAnimation
import org.koitharu.kotatsu.core.prefs.ReaderBackground
import org.koitharu.kotatsu.core.prefs.ReaderControl
import org.koitharu.kotatsu.core.prefs.ReaderMode
import org.koitharu.kotatsu.core.ui.BasePreferenceFragment
import org.koitharu.kotatsu.core.util.ext.getQuantityStringSafe
import org.koitharu.kotatsu.core.util.ext.isMemoryConstrained
import org.koitharu.kotatsu.core.util.ext.setDefaultValueCompat
import org.koitharu.kotatsu.parsers.util.mapToSet
import org.koitharu.kotatsu.parsers.util.names
import org.koitharu.kotatsu.reader.domain.ReaderPreset
import org.koitharu.kotatsu.reader.domain.ReaderTuning
import org.koitharu.kotatsu.reader.translate.TranslateProvider
import org.koitharu.kotatsu.reader.translate.TranslationCoordinator
import org.koitharu.kotatsu.settings.utils.EditTextBindListener
import org.koitharu.kotatsu.settings.utils.MultiSummaryProvider
import org.koitharu.kotatsu.settings.utils.PasswordSummaryProvider
import org.koitharu.kotatsu.settings.utils.PercentSummaryProvider
import org.koitharu.kotatsu.settings.utils.SliderPreference
import javax.inject.Inject

@AndroidEntryPoint
class ReaderSettingsFragment :
    BasePreferenceFragment(R.string.reader_settings),
    SharedPreferences.OnSharedPreferenceChangeListener {

    @Inject
    lateinit var translationCoordinator: TranslationCoordinator

    override fun onCreatePreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        addPreferencesFromResource(R.xml.pref_reader)
        bindTranslateConfigPreferences()
        findPreference<ListPreference>(AppSettings.KEY_READER_MODE)?.run {
            entryValues = ReaderMode.entries.names()
            setDefaultValueCompat(ReaderMode.STANDARD.name)
        }
        findPreference<ListPreference>(AppSettings.KEY_READER_ORIENTATION)?.run {
            entryValues =
                arrayOf(
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED.toString(),
                    ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR.toString(),
                    ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT.toString(),
                    ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE.toString(),
                )
            setDefaultValueCompat(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED.toString())
        }
        findPreference<MultiSelectListPreference>(AppSettings.KEY_READER_CONTROLS)?.run {
            entryValues = ReaderControl.entries.names()
            setDefaultValueCompat(ReaderControl.DEFAULT.mapToSet { it.name })
            summaryProvider = MultiSummaryProvider(R.string.none)
        }
        findPreference<ListPreference>(AppSettings.KEY_READER_BACKGROUND)?.run {
            entryValues = ReaderBackground.entries.names()
            setDefaultValueCompat(ReaderBackground.DEFAULT.name)
        }
        findPreference<ListPreference>(AppSettings.KEY_READER_ANIMATION)?.run {
            entryValues = ReaderAnimation.entries.names()
            setDefaultValueCompat(ReaderAnimation.DEFAULT.name)
        }
        findPreference<ListPreference>(AppSettings.KEY_READER_SCALER)?.run {
            entryValues = ImageScaler.entries.names()
            setDefaultValueCompat(ImageScaler.DEFAULT.name)
        }
        findPreference<ListPreference>(AppSettings.KEY_READER_DOWNSCALER)?.run {
            entryValues = ImageDownscaler.entries.names()
            setDefaultValueCompat(ImageDownscaler.DEFAULT.name)
        }
        findPreference<ListPreference>(AppSettings.KEY_ZOOM_MODE)?.run {
            entryValues = ZoomMode.entries.names()
            setDefaultValueCompat(ZoomMode.FIT_CENTER.name)
        }
        findPreference<ListPreference>(AppSettings.KEY_READER_HIDE_THRESHOLD)?.run {
            entryValues = ReaderHideThreshold.entries.names()
            setDefaultValueCompat(ReaderHideThreshold.OFF.name)
        }
        findPreference<ListPreference>(AppSettings.KEY_READER_TINT)?.run {
            entryValues = ReaderTint.entries.names()
            setDefaultValueCompat(ReaderTint.OFF.name)
        }
        findPreference<SliderPreference>(AppSettings.KEY_READER_TINT_STRENGTH)?.summaryProvider = PercentSummaryProvider()
        findPreference<SliderPreference>(AppSettings.KEY_READER_DIM)?.summaryProvider = PercentSummaryProvider()
        findPreference<SliderPreference>(AppSettings.KEY_WEBTOON_SIDE_PADDING)?.summaryProvider = PercentSummaryProvider()
        findPreference<SliderPreference>(AppSettings.KEY_DOUBLE_PAGE_GAP)?.summaryProvider = PercentSummaryProvider()
        findPreference<SliderPreference>(AppSettings.KEY_READER_BRIGHTNESS)?.summaryProvider = BrightnessSummaryProvider
        findPreference<ListPreference>(AppSettings.KEY_ZOOM_START)?.run {
            entryValues = ZoomStart.entries.names()
            setDefaultValueCompat(ZoomStart.AUTO.name)
        }
        findPreference<MultiSelectListPreference>(AppSettings.KEY_READER_CROP)?.run {
            summaryProvider = MultiSummaryProvider(R.string.disabled)
        }
        findPreference<SliderPreference>(AppSettings.KEY_WEBTOON_ZOOM_OUT)?.summaryProvider = PercentSummaryProvider()
        findPreference<SliderPreference>(AppSettings.KEY_EINK_FLASH_DURATION)?.summaryProvider =
            FlashDurationSummaryProvider
        findPreference<SliderPreference>(AppSettings.KEY_EINK_FLASH_EVERY)?.summaryProvider =
            FlashEverySummaryProvider
        findPreference<ListPreference>(AppSettings.KEY_EINK_FLASH_COLOR)?.run {
            entries =
                arrayOf(
                    getString(R.string.color_white),
                    getString(R.string.color_black),
                )
            entryValues = EInkFlashColor.entries.names()
            setDefaultValueCompat(EInkFlashColor.WHITE.name)
        }
        updateReaderModeDependency()
        setUpPerformance()
    }

    private val tuneKeys = arrayOf(
        AppSettings.KEY_TUNE_AHEAD,
        AppSettings.KEY_TUNE_BEHIND,
        AppSettings.KEY_TUNE_LOADS,
        AppSettings.KEY_TUNE_LOADS_AHEAD,
        AppSettings.KEY_TUNE_OFFSCREEN,
        AppSettings.KEY_TUNE_WT_CACHE,
        AppSettings.KEY_TUNE_WT_POOL,
        AppSettings.KEY_TUNE_NEXT_CHAPTER,
    )

    private fun setUpPerformance() {
        findPreference<ListPreference>(AppSettings.KEY_READER_PRESET)?.run {
            entries = arrayOf(
                getString(R.string.preset_default),
                getString(R.string.preset_performance),
                getString(R.string.preset_custom),
            )
            entryValues = ReaderPreset.entries.names()
            setDefaultValueCompat(ReaderPreset.DEFAULT.name)
            setOnPreferenceChangeListener { _, newValue ->
                ReaderPreset.entries.firstOrNull { it.name == newValue }?.let { preset ->
                    // Commit the preset first: if interrupted, the preset's own values apply, not a half-written Custom
                    settings.readerPreset = preset
                    preset.tuning?.let { showTuning(it) }
                }
                true
            }
        }
        // Moving a slider by hand leaves the presets: the values are then the user's own.
        for (key in tuneKeys) {
            findPreference<SliderPreference>(key)?.setOnPreferenceChangeListener { _, _ ->
                findPreference<ListPreference>(AppSettings.KEY_READER_PRESET)?.value = ReaderPreset.CUSTOM.name
                true
            }
        }
        val summaries = mapOf(
            AppSettings.KEY_TUNE_AHEAD to R.string.tune_ahead_summary,
            AppSettings.KEY_TUNE_BEHIND to R.string.tune_behind_summary,
            AppSettings.KEY_TUNE_LOADS to R.string.tune_loads_summary,
            AppSettings.KEY_TUNE_LOADS_AHEAD to R.string.tune_loads_ahead_summary,
            AppSettings.KEY_TUNE_OFFSCREEN to R.string.tune_offscreen_summary,
            AppSettings.KEY_TUNE_WT_CACHE to R.string.tune_wt_cache_summary,
            AppSettings.KEY_TUNE_WT_POOL to R.string.tune_wt_pool_summary,
            AppSettings.KEY_TUNE_NEXT_CHAPTER to R.string.tune_next_chapter_summary,
        )
        for ((key, descRes) in summaries) {
            findPreference<SliderPreference>(key)?.summaryProvider =
                Preference.SummaryProvider<SliderPreference> { pref ->
                    val value = if (key == AppSettings.KEY_TUNE_AHEAD && pref.value == 0) {
                        pref.context.getString(R.string.tune_auto)
                    } else {
                        pref.value.toString()
                    }
                    "$value · ${pref.context.getString(descRes)}"
                }
        }
        // Show the active preset's values on the sliders
        settings.readerPreset.tuning?.let { showTuning(it) }
    }

    private fun showTuning(t: org.koitharu.kotatsu.reader.domain.ReaderTuning) {
        fun set(key: String, value: Int) {
            findPreference<SliderPreference>(key)?.value = value
        }
        set(AppSettings.KEY_TUNE_AHEAD, t.pagesAhead)
        set(AppSettings.KEY_TUNE_BEHIND, t.pagesBehind)
        set(AppSettings.KEY_TUNE_LOADS, t.loads)
        set(AppSettings.KEY_TUNE_LOADS_AHEAD, t.loadsAhead)
        set(AppSettings.KEY_TUNE_OFFSCREEN, t.offscreenPages)
        set(AppSettings.KEY_TUNE_WT_CACHE, t.webtoonCache)
        set(AppSettings.KEY_TUNE_WT_POOL, t.webtoonPool)
        set(AppSettings.KEY_TUNE_NEXT_CHAPTER, t.nextChapterPages)
    }

    /** Commits [preset] and shows its values: the preset first, so an interruption leaves its own values, not a half-written Custom. */
    private fun applyPreset(preset: ReaderPreset) {
        settings.readerPreset = preset
        findPreference<ListPreference>(AppSettings.KEY_READER_PRESET)?.value = preset.name
        preset.tuning?.let { showTuning(it) }
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        settings.subscribe(this)
        updateTranslateDependencies()
    }

    /** The endpoint, key, model and headers are stored per provider, so they are read and written through [settings]. */
    private fun bindTranslateConfigPreferences() {
        fun bind(key: String, read: () -> String, write: (String) -> Unit) {
            findPreference<EditTextPreference>(key)?.run {
                text = read()
                setOnPreferenceChangeListener { _, newValue ->
                    write((newValue as? String).orEmpty().trim())
                    true
                }
            }
        }
        bind(AppSettings.KEY_TRANSLATE_ENDPOINT, { settings.translateEndpoint }, { settings.translateEndpoint = it })
        bind(AppSettings.KEY_TRANSLATE_API_KEY, { settings.translateApiKey }, { settings.translateApiKey = it })
        findPreference<EditTextPreference>(AppSettings.KEY_TRANSLATE_API_KEY)?.run {
            setOnBindEditTextListener(
                EditTextBindListener(
                    inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_VARIATION_PASSWORD,
                    hint = null,
                    validator = null,
                ),
            )
            summaryProvider = PasswordSummaryProvider()
        }
        bind(AppSettings.KEY_TRANSLATE_MODEL, { settings.translateModel }, { settings.translateModel = it })
        bind(
            AppSettings.KEY_TRANSLATE_CUSTOM_HEADERS,
            { settings.translateCustomHeaders },
            { settings.translateCustomHeaders = it },
        )
        findPreference<ListPreference>(AppSettings.KEY_TRANSLATE_TARGET_LANG)?.run {
            // "auto" only makes sense as a source language
            val keep = entryValues.indices.filter { entryValues[it] != "auto" }
            entries = keep.map { entries[it] }.toTypedArray()
            entryValues = keep.map { entryValues[it] }.toTypedArray()
            val current = settings.translateTargetLanguage
            if (value == null && findIndexOfValue(current) >= 0) value = current
        }
    }

    private fun updateTranslateDependencies() {
        val enabled = settings.isPageTranslationEnabled
        val byok = settings.translateProvider != TranslateProvider.GOOGLE_LENS
        for (key in TRANSLATE_DEPENDENT_KEYS) {
            findPreference<Preference>(key)?.isEnabled = enabled
        }
        for (key in TRANSLATE_BYOK_KEYS) {
            findPreference<Preference>(key)?.run {
                isVisible = byok
                isEnabled = enabled
            }
        }
    }

    override fun onDestroyView() {
        settings.unsubscribe(this)
        super.onDestroyView()
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean = when (preference.key) {
        AppSettings.KEY_READER_TAP_ACTIONS -> {
            router.openReaderTapGridSettings()
            true
        }

        KEY_PRESET_RESET -> {
            applyPreset(ReaderPreset.DEFAULT)
            Snackbar.make(listView, R.string.preset_reset_done, Snackbar.LENGTH_SHORT).show()
            true
        }

        KEY_PRESET_AUTO -> {
            val preset = ReaderTuning.suggestedPreset(requireContext().isMemoryConstrained())
            applyPreset(preset)
            val name = getString(if (preset == ReaderPreset.DEFAULT) R.string.preset_default else R.string.preset_performance)
            Snackbar.make(listView, getString(R.string.preset_auto_done, name), Snackbar.LENGTH_SHORT).show()
            true
        }

        AppSettings.KEY_TRANSLATE_CLEAR_CACHE -> {
            viewLifecycleOwner.lifecycleScope.launch {
                translationCoordinator.clearAll()
                Snackbar.make(listView, R.string.done, Snackbar.LENGTH_SHORT).show()
            }
            true
        }

        AppSettings.KEY_ERASE_TUTORIAL -> {
            settings.reopenTip(AppSettings.TIP_ERASE_TUTORIAL)
            Snackbar.make(listView, R.string.erase_tutorial_again_done, Snackbar.LENGTH_SHORT).show()
            true
        }

        else -> {
            super.onPreferenceTreeClick(preference)
        }
    }

    override fun onSharedPreferenceChanged(
        sharedPreferences: SharedPreferences?,
        key: String?,
    ) {
        when (key) {
            AppSettings.KEY_READER_MODE -> updateReaderModeDependency()

            AppSettings.KEY_TRANSLATE_ENABLED,
            AppSettings.KEY_TRANSLATE_PROVIDER,
            -> {
                bindTranslateConfigPreferences()
                updateTranslateDependencies()
            }
        }
    }

    private fun updateReaderModeDependency() {
        findPreference<Preference>(AppSettings.KEY_READER_MODE_DETECT)?.run {
            isEnabled = settings.defaultReaderMode != ReaderMode.WEBTOON
        }
    }

    private object BrightnessSummaryProvider : Preference.SummaryProvider<SliderPreference> {
        override fun provideSummary(preference: SliderPreference): CharSequence = if (preference.value <= 0) {
            preference.context.getString(R.string.system_default)
        } else {
            preference.context.getString(R.string.percent_string_pattern, preference.value.toString())
        }
    }

    private object FlashDurationSummaryProvider : Preference.SummaryProvider<SliderPreference> {
        override fun provideSummary(preference: SliderPreference): CharSequence = preference.context.getString(R.string.milliseconds_pattern, preference.value)
    }

    private object FlashEverySummaryProvider : Preference.SummaryProvider<SliderPreference> {
        override fun provideSummary(preference: SliderPreference): CharSequence {
            val value = preference.value
            return preference.context.resources.getQuantityStringSafe(R.plurals.pages, value, value)
        }
    }
}

private const val KEY_PRESET_RESET = "reader_preset_reset"
private const val KEY_PRESET_AUTO = "reader_preset_auto"

private val TRANSLATE_BYOK_KEYS = listOf(
    AppSettings.KEY_TRANSLATE_ENDPOINT,
    AppSettings.KEY_TRANSLATE_API_KEY,
    AppSettings.KEY_TRANSLATE_MODEL,
    AppSettings.KEY_TRANSLATE_CUSTOM_HEADERS,
)

private val TRANSLATE_DEPENDENT_KEYS = listOf(
    AppSettings.KEY_TRANSLATE_PROVIDER,
    AppSettings.KEY_TRANSLATE_SOURCE_LANG,
    AppSettings.KEY_TRANSLATE_TARGET_LANG,
    AppSettings.KEY_TRANSLATE_TRIGGER_MODE,
    AppSettings.KEY_TRANSLATE_OVERLAY_BG,
    AppSettings.KEY_TRANSLATE_CONCURRENCY,
    AppSettings.KEY_TRANSLATE_RPM,
    AppSettings.KEY_TRANSLATE_CLEAR_CACHE,
)
