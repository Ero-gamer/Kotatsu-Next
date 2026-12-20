package org.koitharu.kotatsu.reader.ui.config

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import androidx.annotation.StringRes
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.activityViewModels
import androidx.transition.TransitionManager
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.log.AppLog
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.ReaderMode
import org.koitharu.kotatsu.core.ui.sheet.BaseAdaptiveSheet
import org.koitharu.kotatsu.core.util.ext.consume
import org.koitharu.kotatsu.core.util.ext.findParentCallback
import org.koitharu.kotatsu.core.util.ext.observe
import org.koitharu.kotatsu.core.util.ext.setValueRounded
import org.koitharu.kotatsu.core.util.ext.viewLifecycleScope
import org.koitharu.kotatsu.core.util.progress.IntPercentLabelFormatter
import org.koitharu.kotatsu.databinding.SheetReaderConfigBinding
import org.koitharu.kotatsu.reader.domain.PageLoader
import org.koitharu.kotatsu.reader.translate.PageTranslationState
import org.koitharu.kotatsu.reader.translate.TranslateTriggerMode
import org.koitharu.kotatsu.reader.ui.ReaderViewModel
import org.koitharu.kotatsu.reader.ui.ScreenOrientationHelper
import org.koitharu.kotatsu.settings.log.LogViewerActivity
import javax.inject.Inject

@AndroidEntryPoint
class ReaderConfigSheet :
    BaseAdaptiveSheet<SheetReaderConfigBinding>(),
    View.OnClickListener,
    MaterialButtonToggleGroup.OnButtonCheckedListener,
    CompoundButton.OnCheckedChangeListener,
    Slider.OnChangeListener {

    private val viewModel by activityViewModels<ReaderViewModel>()

    @Inject
    lateinit var orientationHelper: ScreenOrientationHelper

    @Inject
    lateinit var mangaRepositoryFactory: MangaRepository.Factory

    @Inject
    lateinit var pageLoader: PageLoader

    private lateinit var mode: ReaderMode
    private lateinit var imageServerDelegate: ImageServerDelegate

    @Inject
    lateinit var settings: AppSettings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = arguments?.getInt(AppRouter.KEY_READER_MODE)
            ?.let { ReaderMode.valueOf(it) }
            ?: ReaderMode.STANDARD
        imageServerDelegate = ImageServerDelegate(
            mangaRepositoryFactory = mangaRepositoryFactory,
            mangaSource = viewModel.getMangaOrNull()?.source,
        )
    }

    override fun onCreateViewBinding(
        inflater: LayoutInflater,
        container: ViewGroup?,
    ): SheetReaderConfigBinding = SheetReaderConfigBinding.inflate(inflater, container, false)

    override fun onViewBindingCreated(
        binding: SheetReaderConfigBinding,
        savedInstanceState: Bundle?,
    ) {
        super.onViewBindingCreated(binding, savedInstanceState)
        observeScreenOrientation()
        binding.buttonStandard.isChecked = mode == ReaderMode.STANDARD
        binding.buttonReversed.isChecked = mode == ReaderMode.REVERSED
        binding.buttonWebtoon.isChecked = mode == ReaderMode.WEBTOON
        binding.buttonVertical.isChecked = mode == ReaderMode.VERTICAL
        binding.buttonBottomToTop.isChecked = mode == ReaderMode.BOTTOM_TO_TOP
        binding.switchDoubleReader.isChecked = settings.isReaderDoubleOnLandscape
        binding.switchDoubleReader.isEnabled = mode == ReaderMode.STANDARD || mode == ReaderMode.REVERSED
        binding.switchDoubleFoldable.isChecked = settings.isReaderDoubleOnFoldable
        binding.switchDoubleFoldable.isEnabled = binding.switchDoubleReader.isEnabled
        binding.switchDoubleCoverPage.isChecked = settings.isReaderDoubleCoverPage
        binding.switchDoubleCoverPage.isEnabled = binding.switchDoubleReader.isEnabled
        binding.sliderDoubleSensitivity.setValueRounded(settings.readerDoublePagesSensitivity * 100f)
        binding.switchVerticalSlider.isChecked = settings.isVerticalSliderEnabled
        binding.switchVerticalSlider.setOnCheckedChangeListener(this)
        binding.sliderDoubleSensitivity.setLabelFormatter(IntPercentLabelFormatter(binding.root.context))
        binding.adjustSensitivitySlider(withAnimation = false)

        binding.checkableGroup.addOnButtonCheckedListener(this)
        binding.buttonSavePage.setOnClickListener(this)
        binding.buttonScreenRotate.setOnClickListener(this)
        binding.buttonSettings.setOnClickListener(this)
        binding.buttonLogger.isVisible = AppLog.isReaderShortcutEnabled(requireContext())
        binding.buttonLogger.setOnClickListener(this)
        binding.buttonImageServer.setOnClickListener(this)
        binding.buttonColorFilter.setOnClickListener(this)
        binding.buttonCrop.setOnClickListener(this)
        viewModel.isColorFilterDisabled.observe(viewLifecycleOwner) { isDisabled ->
            binding.switchColorFilterEnabled.setOnCheckedChangeListener(null)
            binding.switchColorFilterEnabled.isChecked = !isDisabled
            binding.switchColorFilterEnabled.setOnCheckedChangeListener(this)
        }
        binding.buttonScrollTimer.setOnClickListener(this)
        binding.buttonBookmark.setOnClickListener(this)
        binding.buttonImageInfo.setOnClickListener(this)
        bindTranslateControls(binding)
        binding.switchDoubleReader.setOnCheckedChangeListener(this)
        binding.switchDoubleFoldable.setOnCheckedChangeListener(this)
        binding.switchDoubleCoverPage.setOnCheckedChangeListener(this)
        binding.sliderDoubleSensitivity.addOnChangeListener(this)
        bindAnimatedControls(binding)

        viewModel.isBookmarkAdded.observe(viewLifecycleOwner) {
            binding.buttonBookmark.setText(if (it) R.string.bookmark_remove else R.string.bookmark_add)
            binding.buttonBookmark.setCompoundDrawablesRelativeWithIntrinsicBounds(
                if (it) R.drawable.ic_bookmark_checked else R.drawable.ic_bookmark,
                0,
                0,
                0,
            )
        }

        viewLifecycleScope.launch {
            val isAvailable = imageServerDelegate.isAvailable()
            if (isAvailable) {
                bindImageServerTitle()
            }
            binding.buttonImageServer.isVisible = isAvailable
        }
    }

    override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
        val typeMask = WindowInsetsCompat.Type.systemBars()
        viewBinding?.scrollView?.updatePadding(
            bottom = insets.getInsets(typeMask).bottom,
        )
        return insets.consume(v, typeMask, bottom = true)
    }

    override fun onClick(v: View) {
        when (v.id) {
            R.id.button_settings -> {
                router.openReaderSettings()
                dismissAllowingStateLoss()
            }

            R.id.button_logger -> {
                startActivity(Intent(requireContext(), LogViewerActivity::class.java))
                dismissAllowingStateLoss()
            }

            R.id.button_scroll_timer -> {
                findParentCallback(Callback::class.java)?.onScrollTimerClick(false) ?: return
                dismissAllowingStateLoss()
            }

            R.id.button_save_page -> {
                findParentCallback(Callback::class.java)?.onSavePageClick() ?: return
                dismissAllowingStateLoss()
            }

            R.id.button_screen_rotate -> {
                orientationHelper.isLandscape = !orientationHelper.isLandscape
            }

            R.id.button_bookmark -> {
                viewModel.toggleBookmark()
            }

            R.id.button_image_info -> {
                router.showImageInfoSheet()
                dismissAllowingStateLoss()
            }

            R.id.button_crop -> CropMenu.show(v, viewModel)

            R.id.button_color_filter -> {
                val page = viewModel.getCurrentPage() ?: return
                val manga = viewModel.getMangaOrNull() ?: return
                router.openColorFilterConfig(manga, page)
            }

            R.id.button_translate -> {
                viewModel.toggleTranslateCurrentPage()
                dismissAllowingStateLoss()
            }

            R.id.button_ocr -> {
                viewModel.requestOcrCurrentPage()
                dismissAllowingStateLoss()
            }

            R.id.button_translated_text -> {
                viewModel.showTranslatedText()
                dismissAllowingStateLoss()
            }

            R.id.button_read_aloud -> {
                viewModel.requestReadAloud()
                dismissAllowingStateLoss()
            }

            R.id.button_animated_speed -> showSpeedChoice()

            R.id.button_animated_loops -> showLoopsChoice()

            R.id.button_image_server -> viewLifecycleScope.launch {
                if (imageServerDelegate.showDialog(v.context)) {
                    bindImageServerTitle()
                    pageLoader.invalidate(clearCache = true)
                    viewModel.switchChapterBy(0)
                }
            }
        }
    }

    private fun bindTranslateControls(binding: SheetReaderConfigBinding) {
        val enabled = settings.isPageTranslationEnabled
        binding.buttonTranslate.isVisible = enabled
        binding.buttonOcr.isVisible = enabled
        binding.buttonReadAloud.isVisible = enabled
        binding.switchAutoTranslate.isVisible = enabled
        binding.buttonTranslatedText.isVisible = false
        if (!enabled) return
        binding.buttonTranslate.setOnClickListener(this)
        binding.buttonOcr.setOnClickListener(this)
        binding.buttonTranslatedText.setOnClickListener(this)
        binding.buttonReadAloud.setOnClickListener(this)
        binding.switchAutoTranslate.isChecked =
            settings.translateTriggerMode == TranslateTriggerMode.AUTO_ON_PAGE
        binding.switchAutoTranslate.setOnCheckedChangeListener(this)
        viewModel.isReadingAloud.observe(viewLifecycleOwner) { speaking ->
            binding.buttonReadAloud.setText(if (speaking) R.string.read_aloud_stop else R.string.read_aloud)
        }
        val page = viewModel.getCurrentPage() ?: return
        viewModel.translationCoordinator.stateFor(page.id).observe(viewLifecycleOwner) { state ->
            val overflow = (state as? PageTranslationState.Done)?.overflow.orEmpty()
            binding.buttonTranslatedText.isVisible = overflow.isNotEmpty()
            binding.buttonTranslatedText.text = getString(R.string.translated_text_count, overflow.size)
        }
    }

    /** Animation playback options live here, next to the page, instead of only deep in the settings. */
    private fun bindAnimatedControls(binding: SheetReaderConfigBinding) {
        binding.switchAnimatedEnabled.isChecked = settings.isAnimatedImagesEnabled
        binding.switchAnimatedAutoplay.isChecked = settings.isAnimatedAutoplay
        binding.switchAnimatedControls.isChecked = settings.isAnimatedControls
        binding.switchAnimatedAdvance.isChecked = settings.isAnimatedAdvance
        updateAnimatedEnabled(binding)
        binding.switchAnimatedEnabled.setOnCheckedChangeListener(this)
        binding.switchAnimatedAutoplay.setOnCheckedChangeListener(this)
        binding.switchAnimatedControls.setOnCheckedChangeListener(this)
        binding.switchAnimatedAdvance.setOnCheckedChangeListener(this)
        binding.buttonAnimatedSpeed.setOnClickListener(this)
        binding.buttonAnimatedLoops.setOnClickListener(this)
    }

    private fun updateAnimatedEnabled(binding: SheetReaderConfigBinding) {
        val enabled = settings.isAnimatedImagesEnabled
        binding.switchAnimatedAutoplay.isEnabled = enabled
        binding.switchAnimatedControls.isEnabled = enabled
        binding.switchAnimatedAdvance.isEnabled = enabled
        binding.buttonAnimatedSpeed.isEnabled = enabled
        binding.buttonAnimatedLoops.isEnabled = enabled
    }

    private fun showChoice(@StringRes title: Int, entries: Array<String>, checked: Int, onPicked: (Int) -> Unit) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setSingleChoiceItems(entries, checked) { dialog, which ->
                onPicked(which)
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showSpeedChoice() {
        val values = resources.getStringArray(R.array.animated_speed_values)
        val current = settings.animatedSpeed
        showChoice(
            R.string.animated_speed,
            resources.getStringArray(R.array.animated_speed_entries),
            values.indexOfFirst { it.toFloat() == current },
        ) { settings.animatedSpeed = values[it].toFloat() }
    }

    private fun showLoopsChoice() {
        val values = resources.getStringArray(R.array.animated_loops_values)
        val current = settings.animatedLoops
        showChoice(
            R.string.animated_loops,
            resources.getStringArray(R.array.animated_loops_entries),
            values.indexOfFirst { it.toInt() == current },
        ) { settings.animatedLoops = values[it].toInt() }
    }

    override fun onCheckedChanged(buttonView: CompoundButton, isChecked: Boolean) {
        when (buttonView.id) {
            R.id.switch_animated_enabled -> {
                settings.isAnimatedImagesEnabled = isChecked
                viewBinding?.let { updateAnimatedEnabled(it) }
            }

            R.id.switch_animated_autoplay -> settings.isAnimatedAutoplay = isChecked

            R.id.switch_auto_translate -> viewModel.toggleAutoTranslate(isChecked)

            R.id.switch_animated_controls -> settings.isAnimatedControls = isChecked

            R.id.switch_animated_advance -> settings.isAnimatedAdvance = isChecked

            R.id.switch_screen_lock_rotation -> {
                orientationHelper.isLocked = isChecked
            }

            R.id.switch_double_reader -> {
                settings.isReaderDoubleOnLandscape = isChecked
                viewBinding?.adjustSensitivitySlider(withAnimation = true)
                findParentCallback(Callback::class.java)?.onDoubleModeChanged(isChecked)
            }

            R.id.switch_double_foldable -> {
                settings.isReaderDoubleOnFoldable = isChecked
                // Re-evaluate double-page considering foldable state and current manual toggle
                findParentCallback(Callback::class.java)?.onDoubleModeChanged(settings.isReaderDoubleOnLandscape)
            }

            R.id.switch_double_cover_page -> {
                settings.isReaderDoubleCoverPage = isChecked
                findParentCallback(Callback::class.java)?.onDoubleModeChanged(settings.isReaderDoubleOnLandscape)
            }

            R.id.switch_color_filter_enabled -> viewModel.setColorFilterEnabled(isChecked)

            R.id.switch_vertical_slider -> {
                settings.isVerticalSliderEnabled = isChecked
                findParentCallback(Callback::class.java)?.onVerticalSliderChanged(isChecked)
            }
        }
    }

    override fun onValueChange(slider: Slider, value: Float, fromUser: Boolean) {
        settings.readerDoublePagesSensitivity = value / 100f
    }

    override fun onButtonChecked(
        group: MaterialButtonToggleGroup?,
        checkedId: Int,
        isChecked: Boolean,
    ) {
        if (!isChecked) {
            return
        }
        val newMode = when (checkedId) {
            R.id.button_standard -> ReaderMode.STANDARD
            R.id.button_webtoon -> ReaderMode.WEBTOON
            R.id.button_reversed -> ReaderMode.REVERSED
            R.id.button_vertical -> ReaderMode.VERTICAL
            R.id.button_bottom_to_top -> ReaderMode.BOTTOM_TO_TOP
            else -> return
        }
        viewBinding?.run {
            switchDoubleReader.isEnabled = newMode == ReaderMode.STANDARD || newMode == ReaderMode.REVERSED
            switchDoubleFoldable.isEnabled = switchDoubleReader.isEnabled
            adjustSensitivitySlider(withAnimation = true)
        }
        if (newMode == mode) {
            return
        }
        findParentCallback(Callback::class.java)?.onReaderModeChanged(newMode) ?: return
        mode = newMode
    }

    private fun observeScreenOrientation() {
        orientationHelper.observeAutoOrientation()
            .onEach {
                with(requireViewBinding()) {
                    buttonScreenRotate.isGone = it
                    switchScreenLockRotation.isVisible = it
                    updateOrientationLockSwitch()
                }
            }.launchIn(viewLifecycleScope)
    }

    private fun updateOrientationLockSwitch() {
        val switch = viewBinding?.switchScreenLockRotation ?: return
        switch.setOnCheckedChangeListener(null)
        switch.isChecked = orientationHelper.isLocked
        switch.setOnCheckedChangeListener(this)
    }

    private suspend fun bindImageServerTitle() {
        viewBinding?.buttonImageServer?.text = getString(
            R.string.inline_preference_pattern,
            getString(R.string.image_server),
            imageServerDelegate.getValue() ?: getString(R.string.automatic),
        )
    }

    private fun SheetReaderConfigBinding.adjustSensitivitySlider(withAnimation: Boolean) {
        val isSubOptionsVisible = switchDoubleReader.isEnabled && switchDoubleReader.isChecked
        val needTransition = withAnimation && (
            (isSubOptionsVisible != sliderDoubleSensitivity.isVisible) ||
                (isSubOptionsVisible != textDoubleSensitivity.isVisible) ||
                (isSubOptionsVisible != switchDoubleFoldable.isVisible) ||
                (isSubOptionsVisible != switchDoubleCoverPage.isVisible)
            )
        if (needTransition) {
            TransitionManager.beginDelayedTransition(layoutMain)
        }
        sliderDoubleSensitivity.isVisible = isSubOptionsVisible
        textDoubleSensitivity.isVisible = isSubOptionsVisible
        switchDoubleFoldable.isVisible = isSubOptionsVisible
        switchDoubleCoverPage.isVisible = isSubOptionsVisible
    }

    interface Callback {

        fun onReaderModeChanged(mode: ReaderMode)

        fun onDoubleModeChanged(isEnabled: Boolean)

        fun onVerticalSliderChanged(isEnabled: Boolean)

        fun onSavePageClick()

        fun onScrollTimerClick(isLongClick: Boolean)

        fun onBookmarkClick()
    }
}
