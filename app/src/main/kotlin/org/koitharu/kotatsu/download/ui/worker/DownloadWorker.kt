package org.koitharu.kotatsu.download.ui.worker

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.StatFs
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import dagger.Reusable
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.internal.closeQuietly
import okio.IOException
import okio.buffer
import okio.sink
import okio.use
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.exceptions.NotEnoughSpaceException
import org.koitharu.kotatsu.core.image.BitmapDecoderCompat
import org.koitharu.kotatsu.core.image.ImageFormat
import org.koitharu.kotatsu.core.image.ImageFormatProbe
import org.koitharu.kotatsu.core.image.ImageInfo
import org.koitharu.kotatsu.core.image.PageConverter
import org.koitharu.kotatsu.core.image.TallImageSplitter
import org.koitharu.kotatsu.core.image.WebpEncoding
import org.koitharu.kotatsu.core.image.WebpPolicy
import org.koitharu.kotatsu.core.image.WideImageSplitter
import org.koitharu.kotatsu.core.log.AppLog
import org.koitharu.kotatsu.core.model.ids
import org.koitharu.kotatsu.core.model.isLocal
import org.koitharu.kotatsu.core.network.MangaHttpClient
import org.koitharu.kotatsu.core.network.imageproxy.ImageProxyInterceptor
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.util.MimeTypes
import org.koitharu.kotatsu.core.util.Throttler
import org.koitharu.kotatsu.core.util.ext.MimeType
import org.koitharu.kotatsu.core.util.ext.awaitFinishedWorkInfosByTag
import org.koitharu.kotatsu.core.util.ext.awaitUpdateWork
import org.koitharu.kotatsu.core.util.ext.awaitWorkInfosByTag
import org.koitharu.kotatsu.core.util.ext.deleteAwait
import org.koitharu.kotatsu.core.util.ext.deleteWork
import org.koitharu.kotatsu.core.util.ext.deleteWorks
import org.koitharu.kotatsu.core.util.ext.ensureSuccess
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.core.util.ext.getWorkInputData
import org.koitharu.kotatsu.core.util.ext.getWorkSpec
import org.koitharu.kotatsu.core.util.ext.openSource
import org.koitharu.kotatsu.core.util.ext.printStackTraceDebug
import org.koitharu.kotatsu.core.util.ext.toFileOrNull
import org.koitharu.kotatsu.core.util.ext.toMimeType
import org.koitharu.kotatsu.core.util.ext.toMimeTypeOrNull
import org.koitharu.kotatsu.core.util.ext.withTicker
import org.koitharu.kotatsu.core.util.ext.writeAllCancellable
import org.koitharu.kotatsu.core.util.progress.RealtimeEtaEstimator
import org.koitharu.kotatsu.download.domain.DiskSpaceGuard
import org.koitharu.kotatsu.download.domain.DownloadProgress
import org.koitharu.kotatsu.download.domain.DownloadState
import org.koitharu.kotatsu.local.data.LocalMangaRepository
import org.koitharu.kotatsu.local.data.LocalStorageCache
import org.koitharu.kotatsu.local.data.LocalStorageChanges
import org.koitharu.kotatsu.local.data.PageCache
import org.koitharu.kotatsu.local.data.input.LocalMangaParser
import org.koitharu.kotatsu.local.data.output.DownloadIntegrity
import org.koitharu.kotatsu.local.data.output.LocalMangaOutput
import org.koitharu.kotatsu.local.domain.MangaLock
import org.koitharu.kotatsu.local.domain.model.LocalManga
import org.koitharu.kotatsu.parsers.exception.TooManyRequestExceptions
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.model.MangaPage
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.parsers.util.ifNullOrEmpty
import org.koitharu.kotatsu.parsers.util.mapToSet
import org.koitharu.kotatsu.parsers.util.requireBody
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.reader.domain.PageLoader
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlin.random.Random

@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    @MangaHttpClient private val okHttp: OkHttpClient,
    @PageCache private val cache: LocalStorageCache,
    private val localMangaRepository: LocalMangaRepository,
    private val mangaLock: MangaLock,
    private val mangaDataRepository: MangaDataRepository,
    private val mangaRepositoryFactory: MangaRepository.Factory,
    private val settings: AppSettings,
    @LocalStorageChanges private val localStorageChanges: MutableSharedFlow<LocalManga?>,
    private val slowdownDispatcher: DownloadSlowdownDispatcher,
    private val imageProxyInterceptor: ImageProxyInterceptor,
    notificationFactoryFactory: DownloadNotificationFactory.Factory,
) : CoroutineWorker(appContext, params) {

    private val task = DownloadTask(params.inputData)
    private val notificationFactory = notificationFactoryFactory.create(uuid = params.id, isSilent = task.isSilent)
    private val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Volatile
    private var lastPublishedState: DownloadState? = null

    @Volatile
    private var isFinished = false
    private val currentState: DownloadState
        get() = checkNotNull(lastPublishedState)

    private val pauseStateMutex = Mutex()
    private val etaEstimator = RealtimeEtaEstimator()

    // pages in flight <= readyGate (bounds temp files); network <= pageGate; splitting/encoding <= processGate
    private val pageGate = AdaptiveGate(MAX_PAGES_PARALLELISM)
    private val readyGate = Semaphore(MAX_PAGES_IN_FLIGHT)
    private val processGate = Semaphore(MAX_PAGES_PROCESSING)
    private val notificationThrottler = Throttler(400)

    override suspend fun doWork(): Result {
        setForeground(getForegroundInfo())
        val manga = mangaDataRepository.findMangaById(task.mangaId, withChapters = true) ?: return Result.failure()
        publishState(DownloadState(manga = manga, isIndeterminate = true).also { lastPublishedState = it })
        val downloadedIds = getDoneChapters(manga)
        return try {
            val pausingHandle = PausingHandle()
            if (task.isPaused) {
                pausingHandle.pause()
            }
            withContext(pausingHandle) {
                coroutineScope {
                    // Pause and resume show in the notification at once, even while a page is still downloading
                    val watcher = launch {
                        pausingHandle.pausedFlow.collect { isPaused ->
                            pauseStateMutex.withLock {
                                val state = lastPublishedState
                                if (state != null && !state.isFinalState && state.errorMessage == null &&
                                    state.isPaused != isPaused
                                ) {
                                    publishState(state.copy(isPaused = isPaused, eta = -1L, isStuck = false))
                                }
                            }
                        }
                    }
                    try {
                        // Process-wide cap: different manga would otherwise all download at once (RAM, sockets, CPU).
                        downloadGate.withPermit {
                            downloadMangaImpl(manga, task, downloadedIds)
                        }
                    } finally {
                        watcher.cancel()
                    }
                }
            }
            Result.success(currentState.toWorkData())
        } catch (_: CancellationException) {
            AppLog.i(TAG, "download cancelled or stopped by the system")
            withContext(NonCancellable) {
                val notification = notificationFactory.create(currentState.copy(isStopped = true))
                notificationManager.notify(id.hashCode(), notification)
            }
            Result.failure(
                currentState.copy(eta = -1L, isStuck = false).toWorkData(),
            )
        } catch (e: Exception) {
            e.printStackTraceDebug()
            AppLog.e(TAG, "download failed", e)
            Result.failure(
                currentState.copy(
                    error = e,
                    errorMessage = e.getDisplayMessage(applicationContext.resources),
                    eta = -1L,
                    isStuck = false,
                ).toWorkData(),
            )
        } finally {
            // A late progress update from a page still winding down would post the notification again, with
            // nothing left to answer its buttons
            isFinished = true
            notificationManager.cancel(id.hashCode())
        }
    }

    override suspend fun getForegroundInfo() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ForegroundInfo(
            id.hashCode(),
            notificationFactory.create(lastPublishedState),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    } else {
        ForegroundInfo(
            id.hashCode(),
            notificationFactory.create(lastPublishedState),
        )
    }

    private suspend fun downloadMangaImpl(
        subject: Manga,
        task: DownloadTask,
        excludedIds: Set<Long>,
    ) {
        var manga = subject
        val chaptersToSkip = excludedIds.toMutableSet()
        val pausingReceiver = PausingReceiver(id, PausingHandle.current())
        mangaLock.withLock(manga) {
            // Resolved before the receiver is registered: a missing storage throws, and nothing would unregister it
            val destination = localMangaRepository.getOutputDir(manga, task.destination)
            checkNotNull(destination) { applicationContext.getString(R.string.cannot_find_available_storage) }
            ContextCompat.registerReceiver(
                applicationContext,
                pausingReceiver,
                PausingReceiver.createIntentFilter(id),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            val tempFiles = ConcurrentLinkedQueue<File>()
            val prefetchScope = CoroutineScope(currentCoroutineContext() + SupervisorJob(currentCoroutineContext()[Job]))
            val prefetchedPages = HashMap<Long, Deferred<List<MangaPage>?>>()
            val splitTall = settings.isTallSplitEnabled
            val splitQuality = settings.tallSplitQuality
            val webpAuto = settings.isWebpQualityAuto
            val convertWebp = settings.isConvertToWebpOnDownload && WebpEncoding.isNativeAvailable
            val dualSplit = settings.dualPageSplit
            AppLog.i(TAG) {
                "start \"${subject.title.take(60)}\": splitTall=$splitTall dualSplit=$dualSplit " +
                    "convertToWebp=${settings.isConvertToWebpOnDownload} nativeWebp=${WebpEncoding.isNativeAvailable} " +
                    "webpAuto=$webpAuto quality=$splitQuality"
            }
            if (settings.isConvertToWebpOnDownload && !WebpEncoding.isNativeAvailable) {
                AppLog.w(TAG, "Convert to WebP is on but the native WebP encoder is unavailable: pages are kept as downloaded")
            }
            var output: LocalMangaOutput? = null
            try {
                if (manga.isLocal) {
                    manga = localMangaRepository.getRemoteManga(manga)
                        ?: error("Cannot obtain remote manga instance")
                }
                val repo = mangaRepositoryFactory.create(manga.source)
                val mangaDetails = if (manga.chapters.isNullOrEmpty() || manga.description.isNullOrEmpty()) repo.getDetails(manga) else manga
                output = LocalMangaOutput.getOrCreate(
                    root = destination,
                    manga = mangaDetails,
                    format = task.format ?: settings.preferredDownloadFormat,
                )
                val coverUrl = mangaDetails.largeCoverUrl.ifNullOrEmpty { mangaDetails.coverUrl }
                if (!coverUrl.isNullOrEmpty()) {
                    downloadFile(coverUrl, destination, repo.source, tempFiles, validate = false).let { file ->
                        output.addCover(file, getMediaType(coverUrl, file))
                        file.deleteAwait()
                    }
                }
                val chapters = getChapters(mangaDetails, task)
                for ((chapterIndex, chapter) in chapters.withIndex()) {
                    checkIsPaused()
                    if (chaptersToSkip.remove(chapter.value.id)) {
                        publishState(currentState.copy(downloadedChapters = currentState.downloadedChapters + 1))
                        continue
                    }
                    // Before any page is fetched: a full disk pauses here (resume after freeing space) instead of
                    // leaving a truncated archive behind.
                    runFailsafe { DiskSpaceGuard.check(freeBytesOf(destination)) } ?: continue
                    // the page list of this chapter was requested while the previous one downloaded (null = failed)
                    val pages = prefetchedPages.remove(chapter.value.id)?.await()
                        ?: runFailsafe { repo.getPages(chapter.value) }
                        ?: continue
                    chapters.getOrNull(chapterIndex + 1)?.value?.takeIf { it.id !in chaptersToSkip }?.let { next ->
                        prefetchedPages[next.id] = prefetchScope.async {
                            runCatchingCancellable { repo.getPages(next) }.getOrNull()
                        }
                    }
                    val pageCounter = AtomicInteger(0)
                    channelFlow {
                        for ((pageIndex, page) in pages.withIndex()) {
                            checkIsPaused()
                            launch {
                                readyGate.withPermit {
                                    val stored = runFailsafe {
                                        // network stage: limited by the adaptive gate (shrinks on 429)
                                        val (url, file) = pageGate.withPermit {
                                            val pageUrl = repo.getPageUrl(page)
                                            val cached = cache[pageUrl]
                                            pageUrl to (cached ?: downloadFile(pageUrl, destination, repo.source, tempFiles))
                                        }
                                        // CPU/disk stage: does not hold a network permit
                                        processGate.withPermit {
                                            val parts = if (splitTall || dualSplit != AppSettings.DUAL_SPLIT_OFF || convertWebp) {
                                                withContext(Dispatchers.IO) {
                                                    splitOrConvert(
                                                        file = file,
                                                        pageNumber = pageIndex + 1,
                                                        destination = destination,
                                                        tempFiles = tempFiles,
                                                        settings = PageSettings(
                                                            splitTall = splitTall,
                                                            dualSplit = dualSplit,
                                                            convertWebp = convertWebp,
                                                            splitQuality = splitQuality,
                                                            webpAuto = webpAuto,
                                                        ),
                                                    )
                                                }
                                            } else {
                                                null
                                            }
                                            if (parts != null) {
                                                try {
                                                    for ((i, part) in parts.files.withIndex()) {
                                                        output.addPage(
                                                            chapter = chapter,
                                                            file = part,
                                                            pageNumber = pageIndex,
                                                            type = MimeType("image/webp"),
                                                            part = if (parts.isSingle) 0 else i + 1,
                                                        )
                                                    }
                                                } finally {
                                                    parts.files.forEach { it.deleteAwait() }
                                                }
                                            } else {
                                                output.addPage(
                                                    chapter = chapter,
                                                    file = file,
                                                    pageNumber = pageIndex,
                                                    type = getMediaType(url, file),
                                                )
                                            }
                                            if (file.extension == "tmp") {
                                                file.deleteAwait()
                                            }
                                        }
                                    }
                                    if (stored != null) pageGate.onSuccess()
                                    send(pageIndex)
                                }
                            }
                        }
                    }.map {
                        DownloadProgress(
                            totalChapters = chapters.size,
                            currentChapter = chapterIndex,
                            totalPages = pages.size,
                            currentPage = pageCounter.getAndIncrement(),
                        )
                    }.withTicker(2L, TimeUnit.SECONDS).collect { progress ->
                        publishState(
                            currentState.copy(
                                totalChapters = progress.totalChapters,
                                currentChapter = progress.currentChapter,
                                totalPages = progress.totalPages,
                                currentPage = progress.currentPage,
                                isIndeterminate = false,
                                eta = etaEstimator.getEta(),
                                isStuck = etaEstimator.isStuck(),
                            ),
                        )
                    }
                    if (output.flushChapter(chapter.value)) {
                        runCatchingCancellable {
                            localStorageChanges.emit(LocalMangaParser(output.rootFile).getManga(withDetails = false))
                        }.onFailure(Throwable::printStackTraceDebug)
                    }
                    AppLog.i(TAG) { "chapter ${chapterIndex + 1}/${chapters.size} done (${pages.size} pages)" }
                    publishState(currentState.copy(downloadedChapters = currentState.downloadedChapters + 1))
                }
                publishState(currentState.copy(isIndeterminate = true, eta = -1L, isStuck = false))
                output.mergeWithExisting()
                output.finish()
                val localManga = LocalMangaParser(output.rootFile).getManga(withDetails = false)
                localStorageChanges.emit(localManga)
                publishState(currentState.copy(localManga = localManga, eta = -1L, isStuck = false))
            } catch (e: Exception) {
                if (e !is CancellationException) {
                    publishState(
                        currentState.copy(
                            error = e,
                            errorMessage = e.getDisplayMessage(applicationContext.resources),
                        ),
                    )
                }
                throw e
            } finally {
                withContext(NonCancellable) {
                    prefetchScope.cancel()
                    applicationContext.unregisterReceiver(pausingReceiver)
                    output?.closeQuietly()
                    output?.cleanup()
                    tempFiles.forEach { it.deleteAwait() }
                }
            }
        }
    }

    private suspend fun <R> runFailsafe(
        block: suspend () -> R,
    ): R? {
        checkIsPaused()
        var countDown = MAX_FAILSAFE_ATTEMPTS
        failsafe@ while (true) {
            try {
                return block()
            } catch (e: IOException) {
                AppLog.w(TAG) { "request failed (attempt ${MAX_FAILSAFE_ATTEMPTS - countDown + 1}): ${e.javaClass.simpleName}: ${e.message}" }
                if (e is TooManyRequestExceptions) pageGate.onRateLimited()
                val attempt = MAX_FAILSAFE_ATTEMPTS - countDown
                val retryDelay = retryDelayFor(
                    serverDelay = if (e is TooManyRequestExceptions) e.getRetryDelay() else null,
                    attempt = attempt,
                ).let { if (it in 0..MAX_RETRY_DELAY) it + Random.nextLong(JITTER_MS) else it }
                if (countDown <= 0 || e is NotEnoughSpaceException || retryDelay < 0 || retryDelay > MAX_RETRY_DELAY) {
                    val pausingHandle = PausingHandle.current()
                    if (pausingHandle.skipAllErrors()) {
                        return null
                    }
                    pauseStateMutex.withLock {
                        publishState(
                            currentState.copy(
                                isPaused = true,
                                error = e,
                                errorMessage = e.getDisplayMessage(applicationContext.resources),
                                eta = -1L,
                                isStuck = false,
                            ),
                        )
                    }
                    countDown = MAX_FAILSAFE_ATTEMPTS
                    pausingHandle.pause()
                    try {
                        pausingHandle.awaitResumed()
                        if (pausingHandle.skipCurrentError()) {
                            return null
                        }
                    } finally {
                        pauseStateMutex.withLock {
                            publishState(currentState.copy(isPaused = false, error = null, errorMessage = null))
                        }
                    }
                } else {
                    countDown--
                    delay(retryDelay)
                }
            }
        }
    }

    /** Free bytes of the volume holding [dir], or -1 when it cannot be read (the check is then skipped). */
    private suspend fun freeBytesOf(dir: File): Long = runInterruptible(Dispatchers.IO) {
        try {
            StatFs(dir.path).availableBytes
        } catch (_: IllegalArgumentException) {
            -1L
        }
    }

    private suspend fun checkIsPaused() {
        val pausingHandle = PausingHandle.current()
        if (pausingHandle.isPaused) {
            publishState(currentState.copy(isPaused = true, eta = -1L, isStuck = false))
            try {
                pausingHandle.awaitResumed()
            } finally {
                publishState(currentState.copy(isPaused = false))
            }
        }
    }

    private suspend fun getMediaType(url: String, file: File): MimeType? = runInterruptible(Dispatchers.IO) {
        BitmapDecoderCompat.probeMimeType(file)?.let {
            return@runInterruptible it
        }
        MimeTypes.getMimeTypeFromUrl(url)
    }

    /** Pages produced from one downloaded page: split parts (numbered `_01`...) or one converted page. */
    private class PageParts(val files: List<File>, val isSingle: Boolean)

    /** The split / convert choices of one download, passed together to [splitOrConvert]. */
    private data class PageSettings(
        val splitTall: Boolean,
        val dualSplit: Int,
        val convertWebp: Boolean,
        val splitQuality: Int,
        val webpAuto: Boolean,
    )

    /**
     * Splits a tall / wide page or converts it to WebP, per the download settings; null keeps the page as downloaded.
     * Every decision is written to the in-app logger (when it runs) so a page that stayed as it was can be explained.
     */
    private fun splitOrConvert(
        file: File,
        pageNumber: Int,
        destination: File,
        tempFiles: MutableCollection<File>,
        settings: PageSettings,
    ): PageParts? {
        val (splitTall, dualSplit, convertWebp, splitQuality, webpAuto) = settings
        val info = ImageFormatProbe.probe(file)
        AppLog.d(TAG) { "page $pageNumber: ${info.format} ${info.width}x${info.height} ${file.length()} B" }
        if (splitTall && TallImageSplitter.needsSplit(info)) {
            val parts = TallImageSplitter.split(
                source = file,
                target = TallImageSplitter.targetFor(file, info, splitQuality, webpAuto),
            ) {
                destination.createTempFile("webp").also { tempFiles += it }
            }
            if (parts == null) {
                AppLog.w(TAG, "page $pageNumber: tall split failed, page kept as downloaded")
            } else {
                AppLog.d(TAG) { "page $pageNumber: tall split into ${parts.size} parts" }
            }
            return parts?.let { PageParts(it, isSingle = false) }
        }
        if (dualSplit != AppSettings.DUAL_SPLIT_OFF && WideImageSplitter.needsSplit(info)) {
            val parts = WideImageSplitter.split(
                source = file,
                target = TallImageSplitter.targetFor(file, info, splitQuality, webpAuto),
                rightToLeft = dualSplit == AppSettings.DUAL_SPLIT_RTL,
            ) {
                destination.createTempFile("webp").also { tempFiles += it }
            }
            if (parts == null) {
                AppLog.w(TAG, "page $pageNumber: dual-page split failed, page kept as downloaded")
            } else {
                AppLog.d(TAG) { "page $pageNumber: dual-page split into ${parts.size} parts" }
            }
            return parts?.let { PageParts(it, isSingle = false) }
        }
        if (!convertWebp) return null
        if (info.format == ImageFormat.WEBP) {
            AppLog.d(TAG) { "page $pageNumber: already WebP, kept" }
            return null
        }
        if (!PageConverter.isConvertible(info)) {
            AppLog.d(TAG) { "page $pageNumber: kept, cannot convert (${PageConverter.skipReason(info)})" }
            return null
        }
        return convertPage(file, info, splitQuality, webpAuto, destination, tempFiles, pageNumber)
    }

    /** One WebP page of the same size, or null to keep the page as downloaded (cannot encode, or not smaller). */
    private fun convertPage(
        file: File,
        info: ImageInfo,
        fallbackQuality: Int,
        auto: Boolean,
        destination: File,
        tempFiles: MutableCollection<File>,
        pageNumber: Int,
    ): PageParts? {
        val target = WebpPolicy.target(auto, info.format, PageConverter.sourceQuality(file, info), fallbackQuality)
        val bytes = PageConverter.convert(file, info, target)
        if (bytes == null) {
            AppLog.d(TAG) { "page $pageNumber: kept as downloaded (not converted, see the convert lines above)" }
            return null
        }
        // AVIF / JXL are smaller than WebP, but WebP decodes faster and in regions: accepted even when bigger.
        val mayGrow = info.format == ImageFormat.AVIF || info.format == ImageFormat.JXL
        if (!mayGrow && bytes.size.toLong() >= file.length()) {
            AppLog.d(TAG) { "page $pageNumber: kept, WebP ${bytes.size} B is not smaller than the original ${file.length()} B" }
            return null
        }
        val out = destination.createTempFile("webp").also { tempFiles += it }
        return try {
            out.writeBytes(bytes)
            AppLog.d(TAG) { "page $pageNumber: converted ${file.length()} B -> ${bytes.size} B ($target)" }
            PageParts(listOf(out), isSingle = true)
        } catch (e: IOException) {
            AppLog.w(TAG, "page $pageNumber: cannot write the converted page", e)
            out.delete()
            null
        }
    }

    private suspend fun downloadFile(
        url: String,
        destination: File,
        source: MangaSource,
        tempFiles: MutableCollection<File>,
        validate: Boolean = true,
    ): File {
        if (url.startsWith("content:", ignoreCase = true) || url.startsWith("file:", ignoreCase = true)) {
            val uri = url.toUri()
            val cr = applicationContext.contentResolver
            val ext = uri.toFileOrNull()?.let {
                MimeTypes.getNormalizedExtension(it.name)
            } ?: cr.getType(uri)?.toMimeTypeOrNull()?.let { MimeTypes.getExtension(it) }
            val file = destination.createTempFile(ext)
            tempFiles += file
            try {
                cr.openSource(uri).use { input ->
                    file.sink(append = false).buffer().use {
                        it.writeAllCancellable(input)
                    }
                }
            } catch (e: Exception) {
                file.delete()
                throw e
            }
            return file
        }
        val request = PageLoader.createPageRequest(url, source)
        slowdownDispatcher.delay(source)
        return imageProxyInterceptor.interceptPageRequest(request, okHttp)
            .ensureSuccess()
            .use { response ->
                var file: File? = null
                try {
                    response.requireBody().use { body ->
                        file = destination.createTempFile(
                            ext = MimeTypes.getExtension(body.contentType()?.toMimeType()),
                        ).also { tempFiles += it }
                        file.sink(append = false).buffer().use {
                            it.writeAllCancellable(body.source())
                        }
                        if (validate) {
                            // anti-bot / error pages come back as 200: retry instead of storing them as a page
                            if (file.length() == 0L) throw IOException("Empty response body")
                            if (body.contentType()?.subtype.equals("html", ignoreCase = true)) {
                                throw IOException("Unexpected HTML response")
                            }
                            DownloadIntegrity.verifyImageFile(file, body.contentLength())
                        }
                    }
                } catch (e: Exception) {
                    file?.delete()
                    throw e
                }
                checkNotNull(file)
            }
    }

    private fun File.createTempFile(ext: String?) = File(
        this,
        buildString {
            append(UUID.randomUUID().toString())
            if (!ext.isNullOrEmpty()) {
                append('.')
                append(ext)
            }
            append(".tmp")
        },
    )

    private suspend fun publishState(state: DownloadState) {
        if (isFinished) {
            return
        }
        val previousState = currentState
        lastPublishedState = state
        if (previousState.isParticularProgress && state.isParticularProgress) {
            etaEstimator.onProgressChanged(state.progress, state.max)
        } else {
            etaEstimator.reset()
            notificationThrottler.reset()
        }
        if (previousState.isPaused != state.isPaused || previousState.errorMessage != state.errorMessage) {
            // Pause, resume and errors must never be swallowed by the progress throttle: the notification would keep
            // showing the old buttons while the download is in another state
            notificationThrottler.reset()
        }
        val notification = notificationFactory.create(state)
        if (state.isFinalState) {
            if (!notificationFactory.isSilent) {
                notificationManager.notify(id.toString(), id.hashCode(), notification)
            }
        } else if (notificationThrottler.throttle()) {
            notificationManager.notify(id.hashCode(), notification)
        } else {
            return
        }
        setProgress(state.toWorkData())
    }

    private suspend fun getDoneChapters(manga: Manga) = runCatchingCancellable {
        localMangaRepository.getDetails(manga).chapters?.ids()
    }.getOrNull().orEmpty()

    private fun getChapters(
        manga: Manga,
        task: DownloadTask,
    ): List<IndexedValue<MangaChapter>> {
        val chapters = checkNotNull(manga.chapters) { "Chapters list must not be null" }
        val chaptersIdsSet = task.chaptersIds?.toMutableSet()
        val result = ArrayList<IndexedValue<MangaChapter>>((chaptersIdsSet ?: chapters).size)
        val counters = HashMap<String?, Int>()
        for (chapter in chapters) {
            val index = counters[chapter.branch] ?: 0
            counters[chapter.branch] = index + 1
            if (chaptersIdsSet != null && !chaptersIdsSet.remove(chapter.id)) {
                continue
            }
            result.add(IndexedValue(index, chapter))
        }
        if (chaptersIdsSet != null) {
            check(chaptersIdsSet.isEmpty()) {
                "${chaptersIdsSet.size} of ${task.chaptersIds.size} requested chapters not found in manga"
            }
        }
        check(result.isNotEmpty()) { "Chapters list must not be empty" }
        return result
    }

    @Reusable
    class Scheduler @Inject constructor(
        @ApplicationContext private val context: Context,
        private val mangaDataRepository: MangaDataRepository,
        private val workManager: WorkManager,
    ) {

        fun observeWorks(): Flow<List<WorkInfo>> = workManager
            .getWorkInfosByTagFlow(TAG)

        @SuppressLint("RestrictedApi")
        suspend fun getInputData(id: UUID): Data? {
            val spec = workManager.getWorkSpec(id) ?: return null
            return Data.Builder()
                .putAll(spec.input)
                .putLong(DownloadState.DATA_TIMESTAMP, spec.scheduleRequestedAt)
                .build()
        }

        suspend fun getTask(workId: UUID): DownloadTask? = workManager.getWorkInputData(workId)?.let { DownloadTask(it) }

        suspend fun cancel(id: UUID) {
            workManager.cancelWorkById(id).await()
        }

        suspend fun cancelAll() {
            workManager.cancelAllWorkByTag(TAG).await()
        }

        fun pause(id: UUID) = context.sendBroadcast(
            PausingReceiver.getPauseIntent(context, id),
        )

        fun resume(id: UUID) = context.sendBroadcast(
            PausingReceiver.getResumeIntent(context, id),
        )

        fun skip(id: UUID) = context.sendBroadcast(
            PausingReceiver.getSkipIntent(context, id),
        )

        fun skipAll(id: UUID) = context.sendBroadcast(
            PausingReceiver.getSkipAllIntent(context, id),
        )

        suspend fun delete(id: UUID) {
            workManager.deleteWork(id)
        }

        suspend fun delete(ids: Collection<UUID>) {
            val wm = workManager
            ids.forEach { id -> wm.cancelWorkById(id).await() }
            workManager.deleteWorks(ids)
        }

        suspend fun removeCompleted() {
            val finishedWorks = workManager.awaitFinishedWorkInfosByTag(TAG)
            workManager.deleteWorks(finishedWorks.mapToSet { it.id })
        }

        suspend fun updateConstraints(allowMeteredNetwork: Boolean) {
            val constraints = createConstraints(allowMeteredNetwork)
            val works = workManager.awaitWorkInfosByTag(TAG)
            for (work in works) {
                if (work.state.isFinished) {
                    continue
                }
                val request = OneTimeWorkRequestBuilder<DownloadWorker>()
                    .setConstraints(constraints)
                    .addTag(TAG)
                    .setId(work.id)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
                workManager.awaitUpdateWork(request)
            }
        }

        suspend fun schedule(tasks: Collection<Pair<Manga, DownloadTask>>) {
            if (tasks.isEmpty()) {
                return
            }
            val requests = tasks.map { (manga, task) ->
                mangaDataRepository.storeManga(manga, replaceExisting = true)
                OneTimeWorkRequestBuilder<DownloadWorker>()
                    .setConstraints(createConstraints(task.allowMeteredNetwork))
                    .addTag(TAG)
                    .keepResultsForAtLeast(30, TimeUnit.DAYS)
                    .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
                    .setInputData(task.toData())
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
            }
            workManager.enqueue(requests).await()
        }

        private fun createConstraints(allowMeteredNetwork: Boolean) = Constraints.Builder()
            .setRequiredNetworkType(if (allowMeteredNetwork) NetworkType.CONNECTED else NetworkType.UNMETERED)
            .build()
    }

    private companion object {

        const val MAX_FAILSAFE_ATTEMPTS = 2
        const val MAX_CONCURRENT_DOWNLOADS = 2
        const val MAX_PAGES_PARALLELISM = 4
        const val MAX_PAGES_IN_FLIGHT = 8
        const val MAX_PAGES_PROCESSING = 2
        const val JITTER_MS = 500L
        const val MAX_RETRY_DELAY = 7_200_000L // 2 hours
        const val TAG = "download"
        val downloadGate = Semaphore(MAX_CONCURRENT_DOWNLOADS)
    }
}

private const val DOWNLOAD_ERROR_DELAY = 2_000L
private const val MAX_BACKOFF_DELAY = 16_000L

/**
 * Delay before the next attempt. A delay given by the server (Retry-After) wins, even when it is 0.
 * Without one (null, or negative = unknown) it backs off exponentially: 2s, 4s, 8s ... capped at 16s.
 */
internal fun retryDelayFor(serverDelay: Long?, attempt: Int): Long {
    if (serverDelay != null && serverDelay >= 0L) return serverDelay
    return (DOWNLOAD_ERROR_DELAY shl attempt.coerceIn(0, 3)).coerceAtMost(MAX_BACKOFF_DELAY)
}
