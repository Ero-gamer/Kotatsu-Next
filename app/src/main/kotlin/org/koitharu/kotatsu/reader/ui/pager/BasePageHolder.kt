package org.koitharu.kotatsu.reader.ui.pager

import android.content.ComponentCallbacks2
import android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
import android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
import android.content.res.Configuration
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.CallSuper
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.viewbinding.ViewBinding
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.transition.CrossfadeDrawable
import com.davemorrissey.labs.subscaleview.DefaultOnImageEventListener
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.google.android.material.button.MaterialButton
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.BuildConfig
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.exceptions.resolve.ExceptionResolver
import org.koitharu.kotatsu.core.image.CoilImageView
import org.koitharu.kotatsu.core.image.ImageFormatProbe
import org.koitharu.kotatsu.core.image.codecs.NativeAnimatedDrawable
import org.koitharu.kotatsu.core.os.NetworkState
import org.koitharu.kotatsu.core.prefs.ReaderBackground
import org.koitharu.kotatsu.core.ui.list.lifecycle.LifecycleAwareViewHolder
import org.koitharu.kotatsu.core.util.ext.findActivity
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.core.util.ext.isAnimationsEnabled
import org.koitharu.kotatsu.core.util.ext.isFileUri
import org.koitharu.kotatsu.core.util.ext.isMemoryConstrained
import org.koitharu.kotatsu.core.util.ext.isNetworkError
import org.koitharu.kotatsu.core.util.ext.isSerializable
import org.koitharu.kotatsu.core.util.ext.isZipUri
import org.koitharu.kotatsu.core.util.ext.observe
import org.koitharu.kotatsu.core.util.ext.toFileOrNull
import org.koitharu.kotatsu.databinding.LayoutPageInfoBinding
import org.koitharu.kotatsu.parsers.model.MangaPage
import org.koitharu.kotatsu.parsers.util.ifZero
import org.koitharu.kotatsu.reader.domain.PageEdgeColor
import org.koitharu.kotatsu.reader.domain.PageLoader
import org.koitharu.kotatsu.reader.domain.PageStats
import org.koitharu.kotatsu.reader.domain.PageStatsEngine
import org.koitharu.kotatsu.reader.domain.ReaderColorFilter
import org.koitharu.kotatsu.reader.domain.applyOverlay
import org.koitharu.kotatsu.reader.domain.erase.PageMask
import org.koitharu.kotatsu.reader.translate.PageTranslationState
import org.koitharu.kotatsu.reader.translate.ReaderPageEntryPoint
import org.koitharu.kotatsu.reader.translate.TranslateTriggerMode
import org.koitharu.kotatsu.reader.ui.ReaderControlDelegate
import org.koitharu.kotatsu.reader.ui.config.ReaderSettings
import org.koitharu.kotatsu.reader.ui.erase.ErasePageTarget
import org.koitharu.kotatsu.reader.ui.erase.MaskedRegionDecoder
import org.koitharu.kotatsu.reader.ui.pager.vm.PageState
import org.koitharu.kotatsu.reader.ui.pager.vm.PageViewModel
import org.koitharu.kotatsu.reader.ui.pager.webtoon.WebtoonHolder

abstract class BasePageHolder<B : ViewBinding>(
    protected val binding: B,
    loader: PageLoader,
    readerSettingsProducer: ReaderSettings.Producer,
    networkState: NetworkState,
    exceptionResolver: ExceptionResolver,
    lifecycleOwner: LifecycleOwner,
) : LifecycleAwareViewHolder(binding.root, lifecycleOwner),
    DefaultOnImageEventListener,
    ComponentCallbacks2 {

    protected val viewModel = PageViewModel(
        loader = loader,
        settingsProducer = readerSettingsProducer,
        networkState = networkState,
        exceptionResolver = exceptionResolver,
        isWebtoon = this is WebtoonHolder,
    )
    private val pageLoader = loader
    private val hiddenImageChanges = loader.imageHider.rulesChanges

    /** The page told about being on screen, so that it is told when it no longer is, whatever this holder moved on to. */
    private var pageOnScreen: Long? = null
    protected val bindingInfo = LayoutPageInfoBinding.bind(binding.root)
    protected abstract val ssiv: SubsamplingScaleImageView

    /** Animated images play only in paged readers; scrolling (webtoon) holders override this to show them still. */
    protected open val supportsAnimation: Boolean
        get() = true

    protected val animatedView: CoilImageView? by lazy {
        itemView.findViewById(R.id.animatedView)
    }
    private val animToggle: MaterialButton? by lazy {
        itemView.findViewById(R.id.button_anim_toggle)
    }
    private val animSeek: SeekBar? by lazy {
        itemView.findViewById(R.id.seek_anim)
    }
    private val animControls: View? by lazy { itemView.findViewById(R.id.layout_anim_controls) }
    private val animTime: TextView? by lazy { itemView.findViewById(R.id.text_anim_time) }
    private val animSpeedButton: TextView? by lazy { itemView.findViewById(R.id.button_anim_speed) }
    private var animSpeed = 1f
    private var lastPlaybackSettings = readerSettingsProducer.value
    private var animTimeSecond = -1L
    private var animAdvanced = false
    private var visibleEnough = true
    private val animListener = object : NativeAnimatedDrawable.Listener {
        override fun onStateChanged() {
            if (animDrawable?.isRunning != true) AnimationGate.release(this@BasePageHolder)
            updateToggle()
        }

        override fun onFrameShown(index: Int) {
            if (!isSeeking) animSeek?.progress = index
            updateAnimTime()
        }

        override fun onLoopCompleted() {
            if (!settings.isAnimatedAdvance || animAdvanced || !isResumed()) return
            animAdvanced = true
            (context.findActivity() as? ReaderControlDelegate.OnInteractionListener)?.switchPageBy(1)
        }
    }
    private var isSeeking = false

    /** Pinch / double-tap zoom of animated pages; webtoon scrolls and zooms the whole list instead. */
    private val animZoom: AnimatedZoomHelper? by lazy {
        if (this is WebtoonHolder) {
            null
        } else {
            animatedView?.let { view -> AnimatedZoomHelper(view).also { view.setOnTouchListener(it) } }
        }
    }

    // Animated-page state. [animChoice] is the user's explicit play/pause (null = follow the autoplay policy).
    private val animDrawable: NativeAnimatedDrawable?
        get() {
            val shown = animatedView?.drawable
            return shown as? NativeAnimatedDrawable ?: (shown as? CrossfadeDrawable)?.end as? NativeAnimatedDrawable
        }
    private var animatedJob: Job? = null
    private var backgroundJob: Job? = null
    private var translationJob: Job? = null

    /** Set while the translated render replaces the original image of this page. */
    private var translatedState: PageTranslationState.Done? = null
    private val translationEntry: ReaderPageEntryPoint? by lazy(LazyThreadSafetyMode.NONE) {
        val activity = context.findActivity() ?: return@lazy null
        runCatching { EntryPointAccessors.fromActivity(activity, ReaderPageEntryPoint::class.java) }.getOrNull()
    }

    /** What the play button drives: the seekable native drawable, or the system's own animated drawable. */
    private val player: Animatable?
        get() {
            val shown = animatedView?.drawable
            return animDrawable ?: shown as? Animatable ?: (shown as? CrossfadeDrawable)?.end as? Animatable
        }

    /** The loaded page that was routed to the animated view; used to show it normally when that cannot animate. */
    private var animatedSource: PageState.Loaded? = null
    private var animatedPageId = 0L

    // Auto contrast: this page's own brightness range, measured once from a thumbnail of the loaded file.
    private var levelsJob: Job? = null
    private var levelsUri: Uri? = null
    private var levelsResolvedFor: Uri? = null
    private var autoStats: PageStats? = null
    private var isAnimatedPage = false

    /** Set when the animated route failed: the same source must not be routed to the animated view again. */
    private var forceStatic = false
    private var animChoice: Boolean? = null
    private var isUnloadedBySaver = false

    protected val settings: ReaderSettings
        get() = viewModel.settingsProducer.value

    private var preparingStatusRunnable: Runnable? = null
    private var lastColorFilter: Any? = UNSET_SENTINEL
    private var tileLoadErrorCount = 0
    private var autoRetryCount = 0
    private var lastToggleRunning: Boolean? = null

    val context get() = itemView.context

    var boundData: ReaderPage? = null
        private set

    init {
        lifecycleScope.launch(Dispatchers.Main) {
            ssiv.bindToLifecycle(this@BasePageHolder)
            applyMemoryProfile()
            ssiv.addOnImageEventListener(viewModel)
            ssiv.addOnImageEventListener(this@BasePageHolder)
        }
        val clickListener = View.OnClickListener { v ->
            when (v.id) {
                R.id.button_retry -> viewModel.retry(
                    page = boundData?.toMangaPage() ?: return@OnClickListener,
                    isFromUser = true,
                )

                R.id.button_error_details -> viewModel.showErrorDetails(boundData?.url)
            }
        }
        bindingInfo.buttonRetry.setOnClickListener(clickListener)
        bindingInfo.buttonErrorDetails.setOnClickListener(clickListener)
        animatedView?.run {
            allowAnimation = true
            // A crossfade would wrap the animation in a CrossfadeDrawable: it hides the real drawable from the
            // controls and scales/filters every frame a second time
            crossfadeDurationFactor = 0f
            addImageRequestListener(
                object : ImageRequest.Listener {
                    override fun onSuccess(request: ImageRequest, result: SuccessResult) {
                        // A late success of a page this holder has since left must not touch the current one
                        val id = (request.data as? MangaPage)?.id
                        if (id != null && id != animatedPageId) return
                        val native = animDrawable
                        if (native != null && native.frameCount <= 1) {
                            // A single-frame "animation": nothing to play or scrub
                            fallbackToStatic()
                            return
                        }
                        if (native != null) {
                            native.listener = animListener
                            animSpeed = settings.animatedSpeed
                            native.speed = animSpeed
                            native.loopLimit = settings.animatedLoops
                        } else if (player == null) {
                            // Decoded as a plain still (no animation decoder took it): show it as a normal page
                            // instead of a frozen image with controls that do nothing.
                            fallbackToStatic()
                            return
                        }
                        if (native == null) watchSystemAnimation()
                        animZoom?.reset()
                        applyPlayback()
                    }

                    override fun onError(request: ImageRequest, result: ErrorResult) {
                        // A late error of a page this holder has since left must not touch the current one
                        val id = (request.data as? MangaPage)?.id
                        if (id != null && id != animatedPageId) return
                        if (!result.throwable.isNetworkError()) fallbackToStatic()
                    }
                },
            )
        }
        animSeek?.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    animChoice = false
                    animDrawable?.seekTo(progress)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    isSeeking = true
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    isSeeking = false
                }
            },
        )
        itemView.findViewById<View>(R.id.button_anim_prev)?.setOnClickListener { stepAnimation(-1) }
        itemView.findViewById<View>(R.id.button_anim_next)?.setOnClickListener { stepAnimation(1) }
        animSpeedButton?.setOnClickListener {
            val native = animDrawable ?: return@setOnClickListener
            animSpeed = ANIM_SPEEDS.firstOrNull { it > animSpeed + 0.01f } ?: ANIM_SPEEDS.first()
            native.speed = animSpeed
            updateToggle()
        }
        itemView.findViewById<View>(R.id.button_anim_save)?.setOnClickListener {
            val frame = animDrawable?.snapshot() ?: return@setOnClickListener
            val listener = context.findActivity() as? ReaderControlDelegate.OnInteractionListener
            if (listener != null) listener.onSaveFrameClick(frame) else frame.recycle()
        }
        applyControlInsets()
        animToggle?.setOnClickListener {
            if (player == null) return@setOnClickListener
            val running = player?.isRunning == true
            animChoice = !running
            if (!running) {
                systemCompleted = false
                animDrawable?.clearCompleted()
            }
            applyPlayback()
        }
    }

    /**
     * The animation controls sit at the bottom edge of the page, which is also where the system bars come back
     * (a swipe, or the reader menu): keep them clear of the bars so they stay in sight and tappable.
     */
    private fun applyControlInsets() {
        val types = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        for (view in listOfNotNull<View>(animToggle, animSeek, animControls)) {
            val params = view.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
            val baseStart = params.marginStart
            val baseEnd = params.marginEnd
            val baseBottom = params.bottomMargin
            ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
                val bars = insets.getInsets(types)
                val lp = v.layoutParams as? ViewGroup.MarginLayoutParams
                if (lp != null) {
                    // Insets are physical left/right, margins are start/end
                    val rtl = v.layoutDirection == View.LAYOUT_DIRECTION_RTL
                    val start = baseStart + if (rtl) bars.right else bars.left
                    val end = baseEnd + if (rtl) bars.left else bars.right
                    val bottom = baseBottom + bars.bottom
                    if (lp.marginStart != start || lp.marginEnd != end || lp.bottomMargin != bottom) {
                        lp.marginStart = start
                        lp.marginEnd = end
                        lp.bottomMargin = bottom
                        v.layoutParams = lp
                    }
                }
                insets
            }
            // The controls start GONE and may be shown after the one dispatch that happens at attach
            ViewCompat.requestApplyInsets(view)
        }
    }

    /**
     * Memory limits for decoding. Standard values unless the opt-in Memory Saver is on; with it on the
     * decode windows and the global off-screen tile budget are tightened and eager loading is off.
     */
    private fun applyMemoryProfile() {
        val saver = settings.isMemorySaver
        ssiv.isEagerLoadingEnabled = !saver
        // A GPU-filtered tile costs ~16 B/px of GL buffers plus the source, read-back and result bitmaps
        // (~100 MB for a 3 Mpx tile), so smaller tiles are decoded while a GPU filter is on.
        val gpu = settings.isGpuFilterActive
        ssiv.maxTilePixels = when {
            gpu -> TILE_PIXELS_GPU
            saver -> TILE_PIXELS_CONSTRAINED
            else -> TILE_PIXELS_DEFAULT
        }
        // The base layer only has to cover the screen at fit zoom (tiles take over when zooming in), so it
        // scales with the display instead of a flat 4 Mpx: ~1.1 Mpx screens (720x1560) need ~1.7 Mpx.
        val dm = ssiv.resources.displayMetrics
        val screenBased = (dm.widthPixels.toLong() * dm.heightPixels * 3 / 2)
            .coerceIn(BASE_PIXELS_MIN.toLong(), BASE_PIXELS_DEFAULT.toLong()).toInt()
        ssiv.baseLayerMaxPixels = when {
            gpu -> minOf(screenBased, BASE_PIXELS_GPU)
            saver -> minOf(screenBased, BASE_PIXELS_CONSTRAINED)
            else -> screenBased
        }
        // Tight sampling (decode no finer than needed) is the right default on weak devices too, not only
        // when the user switched Memory Saver on.
        ssiv.isTightSampling = saver || ssiv.context.isMemoryConstrained()
        SubsamplingScaleImageView.tileBudgetBytes = if (saver) TILE_BUDGET_CONSTRAINED else TILE_BUDGET_DEFAULT
    }

    @CallSuper
    protected open fun onConfigChanged(settings: ReaderSettings) {
        applyMemoryProfile()
        viewModel.onSettingsChanged(settings)
        settings.applyBackground(itemView)
        val colorFilterChanged = lastColorFilter !== UNSET_SENTINEL && lastColorFilter != settings.effectiveColorFilter
        lastColorFilter = settings.effectiveColorFilter

        when {
            // BitmapConfig or GPU filter params changed: reinstall the region decoder factory
            // (GpuFilteringDecoder when any GPU filter is active) and reload SSIV tiles so
            // the new per-tile GPU shader pass takes effect immediately.
            settings.applyBitmapConfig(ssiv) -> reloadImage()

            // CPU ColorMatrix (brightness/contrast/saturation/grayscale/invert) changed while
            // the page is already displayed: re-apply paint filter to SSIV — instant, zero
            // re-decode cost, no tile reload needed.
            colorFilterChanged && viewModel.state.value is PageState.Shown -> onReady()
        }
        ssiv.applyDownSampling(isResumed())
        val previous = lastPlaybackSettings
        lastPlaybackSettings = settings
        if (isAnimatedPage) {
            animDrawable?.let {
                if (previous.animatedSpeed != settings.animatedSpeed) {
                    animSpeed = settings.animatedSpeed
                    it.speed = animSpeed
                }
                it.loopLimit = settings.animatedLoops
            }
            if (previous.isAnimatedImagesEnabled != settings.isAnimatedImagesEnabled ||
                previous.isAnimatedAutoplay != settings.isAnimatedAutoplay ||
                previous.isMemorySaver != settings.isMemorySaver
            ) {
                applyPlayback()
            } else {
                updateToggle()
            }
        }
    }

    fun reloadImage() {
        translatedState?.let {
            showTranslated(it)
            // A recycled render clears the state; fall through and show the source again.
            if (translatedState != null) return
        }
        val state = viewModel.state.value as? PageState.Shown ?: return
        applyMask(state.mask)
        ssiv.setImage(state.source)
    }

    fun bind(data: ReaderPage) {
        boundData?.let { pageLoader.onPageUnbound(it.id) }
        pageLoader.onPageBound(data.id)
        boundData = data
        isUnloadedBySaver = false
        forceStatic = false
        tileLoadErrorCount = 0
        autoRetryCount = 0
        ssiv.isVisible = true
        resetAnimated()
        backgroundJob?.cancel()
        resetAutoLevels()
        settings.applyBackground(itemView)
        viewModel.onBind(data.toMangaPage())
        onBind(data)
        observeTranslation(data)
    }

    private fun observeTranslation(data: ReaderPage) {
        translationJob?.cancel()
        translatedState = null
        val coordinator = translationEntry?.translationCoordinator() ?: return
        translationJob = lifecycleScope.launch {
            coordinator.stateFor(data.id).collect(::onTranslationState)
        }
    }

    private fun onTranslationState(state: PageTranslationState) {
        when (state) {
            is PageTranslationState.Done -> if (translatedState !== state) showTranslated(state)

            PageTranslationState.Idle -> if (translatedState != null) {
                translatedState = null
                when (val current = viewModel.state.value) {
                    is PageState.Loaded -> routeLoaded(current)
                    is PageState.Shown -> reloadImage()
                    else -> Unit
                }
            }

            else -> Unit
        }
    }

    private fun showTranslated(state: PageTranslationState.Done) {
        if (state.rendered.isRecycled) {
            // Leaving the old state set would keep showStatic / routeLoaded from ever drawing the page again.
            translatedState = null
            return
        }
        translatedState = state
        if (isAnimatedPage) resetAnimated()
        ssiv.isVisible = true
        bindingInfo.layoutProgress.isGone = true
        applyMask(null)
        ssiv.setImage(ImageSource.cachedBitmap(state.rendered))
    }

    /** Starts translating the page that just became current when the user chose to translate automatically. */
    private fun autoTranslateIfNeeded() {
        val entry = translationEntry ?: return
        val page = boundData ?: return
        val prefs = entry.appSettings()
        if (translatedState != null || !prefs.isPageTranslationEnabled || !prefs.isPageTranslationConfigured ||
            prefs.translateTriggerMode != TranslateTriggerMode.AUTO_ON_PAGE
        ) {
            return
        }
        entry.translationCoordinator().requestTranslate(page.toMangaPage())
    }

    @CallSuper
    protected open fun onBind(data: ReaderPage) = Unit

    override fun onCreate() {
        super.onCreate()
        context.registerComponentCallbacks(this)
        viewModel.state.observe(this, ::onStateChanged)
        viewModel.settingsProducer.observe(this, ::onConfigChanged)
        // The first emission is the rules this page was already checked against
        hiddenImageChanges.drop(1).observe(this) { viewModel.recheck() }
    }

    private fun setPageOnScreen(pageId: Long?) {
        pageOnScreen?.takeIf { it != pageId }?.let { pageLoader.setOnScreen(it, false) }
        pageId?.let { pageLoader.setOnScreen(it, true) }
        pageOnScreen = pageId
    }

    override fun onResume() {
        super.onResume()
        setPageOnScreen(boundData?.id)
        applyPlayback()
        autoTranslateIfNeeded()
        // Memory Saver releases a page's decoded image when it is left; bring it back when it is current again.
        if (isUnloadedBySaver) {
            isUnloadedBySaver = false
            if (viewModel.state.value is PageState.Shown) reloadImage()
        }
        ssiv.applyDownSampling(isForeground = true)
        // At most MAX_AUTO_RETRIES silent retries per bind; the retry button is always available.
        if (viewModel.state.value is PageState.Error && !viewModel.isLoading() && autoRetryCount < MAX_AUTO_RETRIES) {
            autoRetryCount++
            boundData?.let { viewModel.retry(it.toMangaPage(), isFromUser = false) }
        }
    }

    override fun onPause() {
        super.onPause()
        setPageOnScreen(null)
        stopAnimated()
        if (settings.isMemorySaver && !isAnimatedPage && !isUnloadedBySaver &&
            viewModel.state.value is PageState.Shown
        ) {
            ssiv.recycle()
            isUnloadedBySaver = true
        }
        ssiv.applyDownSampling(isForeground = false)
    }

    override fun onDestroy() {
        stopAnimated()
        context.unregisterComponentCallbacks(this)
        super.onDestroy()
    }

    open fun onAttachedToWindow() = Unit
    open fun onDetachedFromWindow() = stopAnimated()

    @CallSuper
    open fun onRecycled() {
        translationJob?.cancel()
        translationJob = null
        translatedState = null
        setPageOnScreen(null)
        boundData?.let { pageLoader.onPageUnbound(it.id) }
        boundData = null
        ssiv.removeCallbacks(preparingStatusRunnable)
        preparingStatusRunnable = null
        viewModel.onRecycle()
        ssiv.recycle()
        resetAnimated()
        resetAutoLevels()
        lastColorFilter = UNSET_SENTINEL
        tileLoadErrorCount = 0
        autoRetryCount = 0
    }

    override fun onTileLoadError(e: Throwable) {
        tileLoadErrorCount++
        if (viewModel.state.value !is PageState.Shown) return
        // Each escalation fires once per bind (== not >=): a tile that can never decode must not turn
        // into an endless reload / forced re-download loop.
        when (tileLoadErrorCount) {
            TILE_ERROR_SOFT -> reloadImage()
            TILE_ERROR_HARD -> boundData?.let { viewModel.retry(it.toMangaPage(), isFromUser = false) }
        }
    }

    /**
     * Releases decoded tiles under memory pressure (the GPU renderer keeps no tile cache, so the
     * tile bitmaps held by SSIV are the only thing to free). PageLoader's own file cache is
     * trimmed separately by its own ComponentCallbacks2.
     */
    override fun onTrimMemory(level: Int) {
        ssiv.trimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) animDrawable?.trimCache()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        if (translatedState == null) return
        val page = boundData ?: return
        translationEntry?.translationCoordinator()?.rerender(page.toMangaPage())
    }

    @Deprecated("Deprecated in Java")
    final override fun onLowMemory() = onTrimMemory(TRIM_MEMORY_RUNNING_CRITICAL)

    protected open fun onStateChanged(state: PageState) {
        bindingInfo.layoutError.isVisible = state is PageState.Error
        bindingInfo.layoutProgress.isGone = state.isFinalState()
        val progress = (state as? PageState.Loading)?.progress ?: -1
        if (progress in 0..100) {
            bindingInfo.progressBar.isIndeterminate = false
            bindingInfo.progressBar.setProgressCompat(progress, true)
            bindingInfo.textViewStatus.text =
                context.getString(R.string.percent_string_pattern, progress.toString())
        } else {
            bindingInfo.progressBar.isIndeterminate = true
            bindingInfo.textViewStatus.setText(R.string.loading_)
        }
        when (state) {
            is PageState.Converting -> bindingInfo.textViewStatus.setText(R.string.processing_)

            is PageState.Empty -> Unit

            is PageState.Error -> {
                val e = state.error
                bindingInfo.textViewError.text = e.getDisplayMessage(context.resources)
                bindingInfo.buttonRetry.setText(
                    ExceptionResolver.getResolveStringId(e).ifZero { R.string.try_again },
                )
                bindingInfo.buttonErrorDetails.isVisible = e.isSerializable()
                bindingInfo.layoutError.isVisible = true
                bindingInfo.progressBar.hide()
            }

            is PageState.Loaded -> {
                routeLoaded(state)
            }

            is PageState.Loading -> {
                if (state.preview != null && ssiv.getState() == null) {
                    applyMask(null)
                    ssiv.setImage(state.preview)
                }
            }

            is PageState.Shown -> Unit

            is PageState.Hidden -> ssiv.recycle()
        }
    }

    /** This page as something a scrub can act on, or null while nothing erasable is on it. */
    fun createEraseTarget(): ErasePageTarget? {
        val page = boundData ?: return null
        val uri = viewModel.shownImage ?: return null
        if (!ssiv.isReady || isAnimatedPage) {
            return null
        }
        return ErasePageTarget(page, uri, ssiv, viewModel.shownRegion, viewModel.shownMask, viewModel.state)
    }

    /**
     * Has to run before every image is set, not only when it changes. Applying the bitmap setting swaps the
     * factory for a plain one, and an image set after that would show exactly what was hidden.
     */
    private fun applyMask(mask: PageMask?) {
        val current = ssiv.regionDecoderFactory
        val plain = (current as? MaskedRegionDecoder.Factory)?.delegate ?: current
        ssiv.regionDecoderFactory = if (mask != null) MaskedRegionDecoder.Factory(plain, mask) else plain
    }

    // ── Color filter ──────────────────────────────────────────────────────────
    // GPU filters (denoise, vibrance, sharpening) are installed via GpuFilteringDecoder
    // in applyBitmapConfig and take effect per-tile on decode.
    // ssiv.colorFilter carries only the CPU/Canvas ColorMatrix:
    //   brightness / contrast / saturation / grayscale / invert / book-tint.

    private fun wantsPlayback(): Boolean {
        if (!isAnimatedPage || !settings.isAnimatedImagesEnabled) return false
        // An explicit tap on play wins over the visibility / focus heuristics (they only gate autoplay)
        if (!isResumed()) return false
        // An animation that played its loops to the end stays on its last frame until the user taps play again
        // (the tap clears the flag); a scroll, a resume or an earlier play choice must not replay it
        if (animDrawable?.isCompleted == true || systemCompleted) return false
        if (animChoice == true) return true
        if (!updateVisibleEnough()) return false
        return animChoice ?: (settings.isAnimatedAutoplay && !settings.isMemorySaver && context.isAnimationsEnabled)
    }

    /** Fraction of the page (0..1) that is on screen; only lists where pages scroll partly out of view override it. */
    protected open fun visibleFraction(): Float = 1f

    /** Plays only while at least half visible and keeps playing until it drops under 30% (no flicker at the edge). */
    private fun updateVisibleEnough(): Boolean {
        val fraction = visibleFraction()
        visibleEnough = if (visibleEnough) fraction >= VISIBLE_STOP else fraction >= VISIBLE_START
        return visibleEnough
    }

    /** Called by a scrolling list whenever it moved, so a half-hidden animation can pause / resume. */
    fun onListScrolled() {
        if (isAnimatedPage) applyPlayback(fromScroll = true)
    }

    /** Starts or stops the current animation according to focus, settings and the user's choice. */
    private fun applyPlayback(fromScroll: Boolean = false) {
        val drawable = player
        if (drawable != null) {
            val wanted = wantsPlayback()
            // A scroll tick that changes nothing (already playing / already paused) must cost nothing.
            if (fromScroll && wanted == drawable.isRunning) return
            // A scroll tick never takes the gate from another playing page (a partly visible manual play and a
            // fully visible autoplay page would otherwise steal it back and forth); only a tap or a page change does.
            if (wanted && fromScroll && !drawable.isRunning && AnimationGate.isHeldByOther(this)) return
            if (wanted) {
                AnimationGate.claim(this) {
                    pausePlayer()
                    updateToggle()
                }
                if (!drawable.isRunning) {
                    holderPaused = false
                    drawable.start()
                }
            } else {
                pausePlayer()
                AnimationGate.release(this)
            }
        }
        updateToggle()
    }

    /** The animated route produced no animation: show the page through the regular (zoomable, tiled) viewer. */
    private fun fallbackToStatic() {
        val source = animatedSource ?: return
        animatedSource = null
        if (!isAnimatedPage || boundData == null) return
        forceStatic = true
        // Hides the animated view and its controls too, so the static page is not drawn under a stale frame.
        resetAnimated()
        // The animated route already reported Shown: step back to Loaded so that a failing static decode reaches
        // the error / convert / retry handling instead of being swallowed.
        viewModel.state.update { current ->
            if (current is PageState.Shown) PageState.Loaded(current.source, current.isConverted, current.mask) else current
        }
        showStatic(source)
    }

    private var systemCallback: Any? = null
    private var systemCompleted = false

    /** Set while the holder itself has the animation paused, so the platform's end callback for that stop is ignored. */
    private var holderPaused = false

    private fun pausePlayer() {
        val p = player ?: return
        if (p.isRunning) {
            holderPaused = true
            p.stop()
        }
    }

    /** The platform's own animated drawable has no listener of ours: follow its end so the button shows play again. */
    private fun watchSystemAnimation() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M) return
        val system = player as? android.graphics.drawable.Animatable2 ?: return
        val callback = object : android.graphics.drawable.Animatable2.AnimationCallback() {
            override fun onAnimationEnd(drawable: Drawable?) {
                // A callback of a drawable this holder has already dropped (rebind / reset) must not touch the new page
                // The holder's own pause is reported as an end too: only a natural end counts as completed
                // A restarted animation is running again: an end that arrives now belongs to the earlier run
                if (systemCallback !== this || player !== system || holderPaused || system.isRunning) return
                systemCompleted = true
                AnimationGate.release(this@BasePageHolder)
                updateToggle()
            }
        }
        systemCallback = callback
        system.registerAnimationCallback(callback)
    }

    private fun stepAnimation(delta: Int) {
        animChoice = false
        animDrawable?.step(delta)
    }

    private fun updateAnimTime() {
        val native = animDrawable ?: return
        val time = animTime?.takeIf { animControls?.isVisible == true } ?: return
        val second = native.elapsedMs(native.currentFrame) / 1000
        if (second == animTimeSecond) return
        animTimeSecond = second
        time.text = "${formatClock(second)} / ${formatClock(native.totalMs / 1000)}"
    }

    private fun formatClock(seconds: Long) = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

    private fun stopAnimated() {
        pausePlayer()
        AnimationGate.release(this)
        updateToggle()
    }

    private fun resetAnimated() {
        animatedJob?.cancel()
        animatedJob = null
        stopAnimated()
        isAnimatedPage = false
        animatedSource = null
        animChoice = null
        animAdvanced = false
        visibleEnough = true
        systemCallback = null
        systemCompleted = false
        holderPaused = false
        animatedView?.isVisible = false
        animDrawable?.release()
        animatedView?.disposeImage()
        animToggle?.isVisible = false
        animSeek?.isVisible = false
        animControls?.isVisible = false
        animTimeSecond = -1L
        isSeeking = false
        lastToggleRunning = null
    }

    private fun updateToggle() {
        val button = animToggle ?: return
        // Shown as soon as the page is known to be animated (paged readers), so it reads as animated at first glance
        button.isVisible = isAnimatedPage
        button.isEnabled = player != null
        if (!isAnimatedPage) return
        val native = animDrawable
        animSeek?.let { seek ->
            seek.isVisible = native != null && native.frameCount > 1
            if (seek.isVisible) {
                seek.max = native!!.frameCount - 1
                if (!isSeeking) seek.progress = native.currentFrame
            }
        }
        animControls?.let { controls ->
            controls.isVisible = native != null && native.frameCount > 1 && settings.isAnimatedControls
            if (controls.isVisible) {
                animSpeedButton?.text = formatSpeed(animSpeed)
                animTimeSecond = -1L
                updateAnimTime()
            }
        }
        val running = player?.isRunning == true
        if (lastToggleRunning == running) return
        lastToggleRunning = running
        button.setIconResource(if (running) R.drawable.ic_action_pause else R.drawable.ic_play)
        button.contentDescription = context.getString(if (running) R.string.animation_pause else R.string.animation_play)
    }

    private fun formatSpeed(speed: Float) = (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()) + "×"

    protected fun applyColorFilter() {
        val filter = settings.effectiveColorFilter
        if (ssiv.isReady) {
            ssiv.colorFilter = filter?.toColorFilter(autoStats)
            ssiv.overlayColor = filter?.overlayColor ?: 0
        }
        if (isAnimatedPage) {
            animatedView?.colorFilter = animatedColorFilter()
            animatedView?.applyOverlay(filter?.overlayColor ?: 0)
        }
        if (ssiv.isReady || isAnimatedPage) ensureAutoLevels(filter)
    }

    /**
     * Only the cheap color matrix applies to animations (GPU filters never do). The auto filters use the stats of
     * the first frame: one constant matrix for the whole animation, so nothing flickers between frames.
     */
    private fun animatedColorFilter(): android.graphics.ColorFilter? {
        val filter = settings.effectiveColorFilter ?: return null
        return if (filter.hasAuto && autoStats != null) filter.toColorFilter(autoStats) else filter.toCpuColorFilterOrNull()
    }

    private fun resetAutoLevels() {
        levelsJob?.cancel()
        levelsJob = null
        levelsUri = null
        levelsResolvedFor = null
        autoStats = null
    }

    /** Gets the page's stats (stored, or measured once off the main thread) while an auto filter is on, then re-applies the filter. */
    private fun ensureAutoLevels(filter: ReaderColorFilter?) {
        val uri = levelsUri ?: return
        if (filter?.hasAuto != true || levelsResolvedFor == uri || levelsJob?.isActive == true) return
        levelsJob = lifecycleScope.launch {
            val stats = PageStatsEngine.get(uri)
            if (levelsUri != uri) return@launch
            levelsResolvedFor = uri
            autoStats = stats
            if (stats != null) applyColorFilter()
        }
    }

    private fun applyAutoBackground(state: PageState.Loaded) {
        backgroundJob?.cancel()
        if (settings.background != ReaderBackground.AUTO) return
        val uri = (state.source as? ImageSource.Uri)?.uri ?: return
        backgroundJob = lifecycleScope.launch {
            val color = withContext(Dispatchers.IO) { PageEdgeColor.sample(uri) } ?: return@launch
            if (viewModel.state.value is PageState.Empty) return@launch
            itemView.backgroundTintList = null
            itemView.setBackgroundColor(color)
        }
    }

    private fun showStatic(state: PageState.Loaded) {
        if (translatedState != null) return
        if (isAnimatedPage) resetAnimated()
        ssiv.isVisible = true
        applyAutoBackground(state)
        levelsUri = (state.source as? ImageSource.Uri)?.uri
        bindingInfo.textViewStatus.setText(R.string.loading_)
        applyMask(state.mask)
        ssiv.setImage(state.source)
        ssiv.removeCallbacks(preparingStatusRunnable)
        preparingStatusRunnable = Runnable {
            if (viewModel.state.value is PageState.Loaded) {
                bindingInfo.textViewStatus.setText(R.string.preparing_)
            }
        }.also { ssiv.postDelayed(it, PREPARING_STATUS_DELAY_MS) }
    }

    /**
     * Decides animated vs static from the file content (header sniff, cached), never from the name,
     * so wrong extensions and animated WebP/AVIF/APNG/JXL are routed correctly.
     */
    private fun routeLoaded(state: PageState.Loaded) {
        if (translatedState != null) return
        animatedJob?.cancel()
        val uri = (state.source as? ImageSource.Uri)?.uri
        val page = boundData
        if (uri == null || page == null || forceStatic || !supportsAnimation || !settings.isAnimatedImagesEnabled ||
            animatedView == null
        ) {
            showStatic(state)
            return
        }
        animatedJob = lifecycleScope.launch {
            val animated = withContext(Dispatchers.IO) { isAnimatedContent(uri) }
            if (viewModel.state.value !== state) return@launch
            if (animated && settings.isAnimatedImagesEnabled) {
                showAnimated(page, state)
                bindingInfo.layoutProgress.isGone = true
            } else {
                showStatic(state)
            }
        }
    }

    /** Content sniffs are cached per source: opening a big CBZ's central directory again on every rebind is costly. */
    private fun isAnimatedContent(uri: android.net.Uri): Boolean {
        val key = animatedKey(uri) ?: return probeAnimated(uri)
        synchronized(animatedCache) { animatedCache[key] }?.let { return it }
        return probeAnimated(uri).also { synchronized(animatedCache) { animatedCache[key] = it } }
    }

    private fun animatedKey(uri: android.net.Uri): String? {
        val file = when {
            uri.isFileUri() -> uri.toFileOrNull()
            uri.isZipUri() -> java.io.File(uri.schemeSpecificPart)
            else -> null
        } ?: return null
        return "${uri.fragment}|${file.path}|${file.length()}|${file.lastModified()}"
    }

    private fun probeAnimated(uri: android.net.Uri): Boolean = try {
        when {
            uri.isFileUri() -> uri.toFileOrNull()?.let { ImageFormatProbe.probe(it).animated } == true

            uri.isZipUri() -> java.util.zip.ZipFile(uri.schemeSpecificPart).use { zip ->
                val entry = zip.getEntry(uri.fragment ?: return false) ?: return false
                val head = ByteArray(32 * 1024)
                val n = zip.getInputStream(entry).use { it.read(head).coerceAtLeast(0) }
                ImageFormatProbe.probe(head, n, truncated = entry.size > n).animated
            }

            else -> false
        }
    } catch (e: java.io.IOException) {
        false
    }

    private fun showAnimated(page: ReaderPage, loadedState: PageState.Loaded) {
        ssiv.isVisible = false
        isAnimatedPage = true
        animatedSource = loadedState
        animatedPageId = page.id
        levelsUri = (loadedState.source as? ImageSource.Uri)?.uri
        animatedView?.let {
            it.colorFilter = animatedColorFilter()
            it.applyOverlay(settings.effectiveColorFilter?.overlayColor ?: 0)
            it.isVisible = true
            it.setImageAsync(page)
        }
        ensureAutoLevels(settings.effectiveColorFilter)
        updateToggle()
        viewModel.state.update { currentState ->
            if (currentState is PageState.Loaded) {
                PageState.Shown(loadedState.source, loadedState.isConverted, loadedState.mask)
            } else {
                currentState
            }
        }
    }

    /**
     * Whether a page that is not in the foreground is re-decoded at a lower resolution. Costs a
     * full re-decode on every change, so a holder that is constantly shown and hidden while the
     * app stays in the foreground (webtoon) opts out.
     */
    protected open val usesBackgroundDownSampling: Boolean
        get() = true

    protected fun SubsamplingScaleImageView.applyDownSampling(isForeground: Boolean) {
        downSampling = when {
            isForeground || !usesBackgroundDownSampling || !settings.isReaderOptimizationEnabled -> 1
            BuildConfig.DEBUG -> 32
            settings.isMemorySaver -> 8
            else -> 4
        }
    }

    private companion object {
        private const val PREPARING_STATUS_DELAY_MS = 600L
        private const val TILE_ERROR_SOFT = 1
        private const val TILE_ERROR_HARD = 3
        private const val MAX_AUTO_RETRIES = 2
        private const val TILE_PIXELS_DEFAULT = 3_145_728
        private const val TILE_PIXELS_CONSTRAINED = 2_359_296
        private const val BASE_PIXELS_DEFAULT = 4_000_000
        private const val BASE_PIXELS_MIN = 1_500_000
        private const val BASE_PIXELS_CONSTRAINED = 3_000_000
        private const val TILE_PIXELS_GPU = 1_048_576
        private const val BASE_PIXELS_GPU = 2_000_000
        private const val TILE_BUDGET_DEFAULT = 64L * 1024 * 1024
        private const val TILE_BUDGET_CONSTRAINED = 32L * 1024 * 1024
        private const val VISIBLE_START = 0.5f
        private const val VISIBLE_STOP = 0.3f
        private val UNSET_SENTINEL = Any()

        // Source -> "is animated", small LRU shared by all holders.
        private val animatedCache = object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 256
        }
        private val ANIM_SPEEDS = floatArrayOf(0.5f, 1f, 1.5f, 2f, 3f)
    }
}
