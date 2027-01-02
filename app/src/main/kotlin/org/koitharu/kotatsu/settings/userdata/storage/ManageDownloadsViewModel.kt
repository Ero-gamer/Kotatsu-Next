package org.koitharu.kotatsu.settings.userdata.storage

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.toCollection
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.util.ext.computeSize
import org.koitharu.kotatsu.core.util.ext.printStackTraceDebug
import org.koitharu.kotatsu.local.data.LocalMangaRepository
import org.koitharu.kotatsu.local.data.index.LocalMangaIndex
import org.koitharu.kotatsu.local.domain.DeleteReadChaptersUseCase
import org.koitharu.kotatsu.local.domain.model.LocalManga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class ManageDownloadsViewModel @Inject constructor(
    private val localMangaRepository: LocalMangaRepository,
    private val localMangaIndex: LocalMangaIndex,
    private val deleteReadChaptersUseCase: DeleteReadChaptersUseCase,
    private val db: MangaDatabase,
) : ViewModel() {

    enum class SortMode {
        OLDEST,
        LARGEST,
        NEWEST,
        TITLE,
    }

    /**
     * One-off results for the snackbar. Never English text: the screen formats each one from
     * resources, so every message follows the app's language.
     */
    @Immutable
    sealed interface StatusMessage {

        /** [deletedCount] items removed, freeing [freedBytes]; [failedCount] requested ones could not be removed. */
        data class ItemsDeleted(
            val deletedCount: Int,
            val failedCount: Int,
            val freedBytes: Long,
        ) : StatusMessage

        data object ItemsDeleteFailed : StatusMessage

        data class ItemDeleted(val title: String, val freedBytes: Long) : StatusMessage

        data class ItemDeleteFailed(val title: String) : StatusMessage

        data class ReadChaptersCleaned(val count: Int) : StatusMessage

        data object NothingToClean : StatusMessage

        data object CleanFailed : StatusMessage

        data class ChaptersDeleted(val count: Int, val freedBytes: Long) : StatusMessage

        data object ChaptersDeleteFailed : StatusMessage
    }

    @Immutable
    data class ChapterRowUi(
        val id: Long,
        /** The chapter's own title, or null to let the screen name it ("Chapter 12"). */
        val title: String?,
        /** Position in the list, from 0. */
        val index: Int,
        val number: Float,
        val branch: String?,
        val isRead: Boolean,
    )

    @Immutable
    data class DownloadedItemUi(
        val localManga: LocalManga,
        /** Unique per-file key on disk; two copies of the same manga can share [id]. */
        val key: String,
        val id: Long,
        val title: String,
        val coverUrl: String?,
        val sizeBytes: Long,
        val downloadedAt: Long,
        val chapterCount: Int,
        val readChapterCount: Int,
        val isSelected: Boolean = false,
    ) {
        val canManageChapters: Boolean
            get() = chapterCount > 0
    }

    @Immutable
    data class PartsSheetState(
        val itemKey: String,
        val title: String,
        val coverUrl: String?,
        val sizeBytes: Long,
        val downloadedAt: Long,
        val isLoading: Boolean = true,
        val isDeleting: Boolean = false,
        val chapters: List<ChapterRowUi> = emptyList(),
        val selectedIds: Set<Long> = emptySet(),
    ) {
        val readCount: Int
            get() = chapters.count { it.isRead }

        val isAllSelected: Boolean
            get() = chapters.isNotEmpty() && selectedIds.size >= chapters.size
    }

    @Immutable
    data class UiState(
        val isLoading: Boolean = true,
        val isWorking: Boolean = false,
        val items: List<DownloadedItemUi> = emptyList(),
        val sortMode: SortMode = SortMode.OLDEST,
        val searchQuery: String = "",
        val partsSheet: PartsSheetState? = null,
        val statusMessage: StatusMessage? = null,
    ) {
        val totalBytes: Long
            get() = items.sumOf { it.sizeBytes }

        /** Something that "Clean read chapters" can act on. */
        val hasCleanableItems: Boolean
            get() = items.any { it.canManageChapters }

        val readChapterTotal: Int
            get() = items.sumOf { it.readChapterCount }

        val visibleItems: List<DownloadedItemUi>
            get() {
                val q = searchQuery.trim()
                val filtered = if (q.isEmpty()) items else items.filter { it.title.contains(q, ignoreCase = true) }
                val byTitle: (DownloadedItemUi) -> String = { it.title.lowercase(Locale.ROOT) }
                return when (sortMode) {
                    SortMode.OLDEST -> filtered.sortedWith(
                        compareBy<DownloadedItemUi> { it.downloadedAt }.thenBy(byTitle),
                    )

                    SortMode.NEWEST -> filtered.sortedWith(
                        compareByDescending<DownloadedItemUi> { it.downloadedAt }.thenBy(byTitle),
                    )

                    SortMode.LARGEST -> filtered.sortedWith(
                        compareByDescending<DownloadedItemUi> { it.sizeBytes }.thenBy(byTitle),
                    )

                    SortMode.TITLE -> filtered.sortedBy(byTitle)
                }
            }

        val selectedItems: List<DownloadedItemUi>
            get() = items.filter { it.isSelected }

        val selectedBytes: Long
            get() = items.sumOf { if (it.isSelected) it.sizeBytes else 0L }
    }

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var sheetJob: Job? = null
    private var actionJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch(Dispatchers.IO) {
            val prevSelected = _uiState.value.items.filter { it.isSelected }.mapTo(HashSet()) { it.key }
            _uiState.update { it.copy(isLoading = it.items.isEmpty()) }

            val raw = runCatchingCancellable {
                localMangaRepository.getRawListAsFlow().toCollection(ArrayList())
            }.onFailure {
                it.printStackTraceDebug()
            }.getOrDefault(ArrayList())

            val uniqueRaw = deduplicateByFile(raw)
            val sem = Semaphore(6)
            val loaded = coroutineScope {
                uniqueRaw.map { (key, local) ->
                    async {
                        sem.withPermit {
                            buildItemUi(local, key = key, isSelected = key in prevSelected)
                        }
                    }
                }.awaitAll()
            }

            _uiState.update { it.copy(isLoading = false, items = loaded) }
        }
    }

    private suspend fun buildItemUi(local: LocalManga, key: String, isSelected: Boolean): DownloadedItemUi {
        val file = local.file
        val size = runCatchingCancellable { file.computeSize() }.getOrDefault(file.length().coerceAtLeast(0L))
        val downloadedAt = local.createdAt.takeIf { it > 0L } ?: file.lastModified().coerceAtLeast(0L)

        val chapters = runCatchingCancellable {
            localMangaRepository.getDetails(local.manga)
        }.getOrNull()?.chapters.orEmpty()
        val readCount = if (chapters.isNotEmpty()) findReadChapterIds(local.manga.id, chapters).size else 0

        return DownloadedItemUi(
            localManga = local,
            key = key,
            id = local.manga.id,
            title = local.manga.title,
            coverUrl = local.manga.coverUrl,
            sizeBytes = size,
            downloadedAt = downloadedAt,
            chapterCount = chapters.size,
            readChapterCount = readCount,
            isSelected = isSelected,
        )
    }

    /** Chapters before the one last read, in that chapter's branch: the ones "Clean read chapters" would remove. */
    private suspend fun findReadChapterIds(mangaId: Long, chapters: List<MangaChapter>): Set<Long> {
        val history = runCatching { db.getHistoryDao().find(mangaId) }.getOrNull() ?: return emptySet()
        val current = chapters.firstOrNull { it.id == history.chapterId } ?: return emptySet()
        val branchChapters = chapters.filter { it.branch == current.branch }
        val idx = branchChapters.indexOfFirst { it.id == current.id }
        if (idx <= 0) return emptySet()
        return branchChapters.take(idx).mapTo(HashSet()) { it.id }
    }

    fun setSortMode(mode: SortMode) {
        _uiState.update { it.copy(sortMode = mode) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun toggleSelect(itemKey: String) {
        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.key == itemKey) item.copy(isSelected = !item.isSelected) else item
                },
            )
        }
    }

    fun selectAllVisible(selected: Boolean) {
        _uiState.update { state ->
            val visibleKeys = state.visibleItems.mapTo(HashSet()) { it.key }
            state.copy(
                items = state.items.map { item ->
                    if (item.key in visibleKeys) item.copy(isSelected = selected) else item
                },
            )
        }
    }

    fun clearSelection() {
        _uiState.update { state ->
            state.copy(items = state.items.map { if (it.isSelected) it.copy(isSelected = false) else it })
        }
    }

    fun deleteItems(keys: Set<String>) {
        if (keys.isEmpty() || _uiState.value.isWorking) return
        val targets = _uiState.value.items.filter { it.key in keys }
        if (targets.isEmpty()) return

        actionJob?.cancel()
        actionJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isWorking = true, statusMessage = null) }
            val deleted = ArrayList<DownloadedItemUi>(targets.size)
            for (item in targets) {
                val ok = runCatchingCancellable {
                    localMangaRepository.delete(item.localManga.manga)
                }.onFailure {
                    it.printStackTraceDebug()
                }.getOrDefault(false)
                if (ok) {
                    deleted.add(item)
                }
            }
            val deletedKeys = deleted.mapTo(HashSet()) { it.key }
            restoreOtherCopies(deleted)
            val freed = deleted.sumOf { it.sizeBytes }
            val message = when {
                deleted.isEmpty() -> StatusMessage.ItemsDeleteFailed

                deleted.size == 1 && targets.size == 1 -> StatusMessage.ItemDeleted(deleted.single().title, freed)

                else -> StatusMessage.ItemsDeleted(
                    deletedCount = deleted.size,
                    failedCount = targets.size - deleted.size,
                    freedBytes = freed,
                )
            }
            _uiState.update {
                it.copy(
                    isWorking = false,
                    items = it.items.filterNot { item -> item.key in deletedKeys },
                    partsSheet = it.partsSheet?.takeUnless { s -> s.itemKey in deletedKeys },
                    statusMessage = message,
                )
            }
        }
    }

    fun cleanReadChapters() {
        if (_uiState.value.isWorking) return
        actionJob?.cancel()
        actionJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isWorking = true, statusMessage = null) }
            val result = runCatchingCancellable {
                deleteReadChaptersUseCase()
            }.onFailure {
                it.printStackTraceDebug()
            }
            val removed = result.getOrDefault(0)
            _uiState.update {
                it.copy(
                    isWorking = false,
                    statusMessage = when {
                        result.isFailure -> StatusMessage.CleanFailed
                        removed > 0 -> StatusMessage.ReadChaptersCleaned(removed)
                        else -> StatusMessage.NothingToClean
                    },
                )
            }
            if (removed > 0) {
                refresh()
            }
        }
    }

    /** Opens the item's sheet: its chapters to pick from. */
    fun openItemParts(itemKey: String) {
        val item = _uiState.value.items.firstOrNull { it.key == itemKey } ?: return

        sheetJob?.cancel()
        _uiState.update {
            it.copy(
                partsSheet = PartsSheetState(
                    itemKey = item.key,
                    title = item.title,
                    coverUrl = item.coverUrl,
                    sizeBytes = item.sizeBytes,
                    downloadedAt = item.downloadedAt,
                ),
            )
        }

        sheetJob = viewModelScope.launch(Dispatchers.IO) {
            val details = runCatchingCancellable {
                localMangaRepository.getDetails(item.localManga.manga)
            }.onFailure {
                it.printStackTraceDebug()
            }.getOrNull()
            val chapters = details?.chapters.orEmpty()
            val readIds = if (chapters.isNotEmpty()) {
                findReadChapterIds(item.id, chapters)
            } else {
                emptySet()
            }
            val rows = chapters.mapIndexed { idx, ch ->
                ChapterRowUi(
                    id = ch.id,
                    title = ch.title?.takeIf { it.isNotBlank() },
                    index = idx,
                    number = ch.number,
                    branch = ch.branch,
                    isRead = ch.id in readIds,
                )
            }
            _uiState.update { state ->
                val sheet = state.partsSheet ?: return@update state
                if (sheet.itemKey != itemKey) return@update state
                state.copy(
                    partsSheet = sheet.copy(
                        isLoading = false,
                        chapters = rows,
                        selectedIds = readIds,
                    ),
                )
            }
        }
    }

    fun dismissPartsSheet() {
        sheetJob?.cancel()
        _uiState.update { it.copy(partsSheet = null) }
    }

    fun toggleChapterSelected(chapterId: Long) {
        _uiState.update { state ->
            val sheet = state.partsSheet ?: return@update state
            val next = if (chapterId in sheet.selectedIds) {
                sheet.selectedIds - chapterId
            } else {
                sheet.selectedIds + chapterId
            }
            state.copy(partsSheet = sheet.copy(selectedIds = next))
        }
    }

    fun selectReadChaptersInSheet() {
        _uiState.update { state ->
            val sheet = state.partsSheet ?: return@update state
            val readIds = sheet.chapters.filter { it.isRead }.mapTo(HashSet()) { it.id }
            state.copy(partsSheet = sheet.copy(selectedIds = readIds))
        }
    }

    fun selectOldestHalfInSheet() {
        _uiState.update { state ->
            val sheet = state.partsSheet ?: return@update state
            val count = (sheet.chapters.size / 2).coerceAtLeast(1)
            val ids = sheet.chapters.take(count).mapTo(HashSet()) { it.id }
            state.copy(partsSheet = sheet.copy(selectedIds = ids))
        }
    }

    fun selectAllInSheet(selected: Boolean) {
        _uiState.update { state ->
            val sheet = state.partsSheet ?: return@update state
            val ids = if (selected) sheet.chapters.mapTo(HashSet()) { it.id } else emptySet()
            state.copy(partsSheet = sheet.copy(selectedIds = ids))
        }
    }

    /** Deletes the item shown in the sheet as a whole (every chapter at once). */
    fun deleteSheetItem() {
        val sheet = _uiState.value.partsSheet ?: return
        if (sheet.isDeleting) return
        val item = _uiState.value.items.firstOrNull { it.key == sheet.itemKey } ?: return
        deleteWholeItem(item)
    }

    fun deleteSelectedChaptersInSheet() {
        val sheet = _uiState.value.partsSheet ?: return
        if (sheet.selectedIds.isEmpty() || sheet.isDeleting || _uiState.value.isWorking) return
        val item = _uiState.value.items.firstOrNull { it.key == sheet.itemKey } ?: return
        if (sheet.isAllSelected) {
            deleteWholeItem(item)
            return
        }
        val selected = sheet.selectedIds

        actionJob?.cancel()
        actionJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { s ->
                s.copy(
                    isWorking = true,
                    statusMessage = null,
                    partsSheet = s.partsSheet?.copy(isDeleting = true),
                )
            }
            val ok = runCatchingCancellable {
                localMangaRepository.deleteChapters(item.localManga.manga, selected)
                true
            }.onFailure {
                it.printStackTraceDebug()
            }.getOrDefault(false)

            if (ok) {
                val updatedItem = buildItemUi(item.localManga, key = item.key, isSelected = item.isSelected)
                val remainingChapters = sheet.chapters.filterNot { it.id in selected }
                _uiState.update { s ->
                    s.copy(
                        isWorking = false,
                        items = s.items.map { if (it.key == item.key) updatedItem else it },
                        partsSheet = if (remainingChapters.isEmpty()) {
                            null
                        } else {
                            s.partsSheet?.copy(
                                isDeleting = false,
                                sizeBytes = updatedItem.sizeBytes,
                                chapters = remainingChapters,
                                selectedIds = emptySet(),
                            )
                        },
                        statusMessage = StatusMessage.ChaptersDeleted(
                            count = selected.size,
                            freedBytes = (item.sizeBytes - updatedItem.sizeBytes).coerceAtLeast(0L),
                        ),
                    )
                }
            } else {
                _uiState.update { s ->
                    s.copy(
                        isWorking = false,
                        partsSheet = s.partsSheet?.copy(isDeleting = false),
                        statusMessage = StatusMessage.ChaptersDeleteFailed,
                    )
                }
            }
        }
    }

    // Deleting drops the index entry of the title, which another copy of it may still need
    private suspend fun restoreOtherCopies(deleted: List<DownloadedItemUi>) {
        val deletedKeys = deleted.mapTo(HashSet()) { it.key }
        val deletedIds = deleted.mapTo(HashSet()) { it.localManga.manga.id }
        _uiState.value.items
            .filter { it.key !in deletedKeys && it.localManga.manga.id in deletedIds }
            .forEach { item ->
                runCatchingCancellable {
                    localMangaIndex.restorePath(item.localManga)
                }.onFailure { it.printStackTraceDebug() }
            }
    }

    private fun deleteWholeItem(item: DownloadedItemUi) {
        if (_uiState.value.isWorking) return
        actionJob?.cancel()
        actionJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { s ->
                s.copy(
                    isWorking = true,
                    statusMessage = null,
                    partsSheet = s.partsSheet?.copy(isDeleting = true),
                )
            }
            val ok = runCatchingCancellable {
                localMangaRepository.delete(item.localManga.manga)
            }.onFailure {
                it.printStackTraceDebug()
            }.getOrDefault(false)
            if (ok) {
                restoreOtherCopies(listOf(item))
            }
            _uiState.update { s ->
                s.copy(
                    isWorking = false,
                    items = if (ok) s.items.filterNot { it.key == item.key } else s.items,
                    partsSheet = if (ok) null else s.partsSheet?.copy(isDeleting = false),
                    statusMessage = if (ok) {
                        StatusMessage.ItemDeleted(item.title, item.sizeBytes)
                    } else {
                        StatusMessage.ItemDeleteFailed(item.title)
                    },
                )
            }
        }
    }

    companion object {

        internal fun fileKeyOf(local: LocalManga): String = runCatching { local.file.canonicalPath }.getOrDefault(local.file.absolutePath)

        internal fun deduplicateByFile(raw: List<LocalManga>): List<Pair<String, LocalManga>> {
            val seen = HashSet<String>(raw.size)
            return buildList(raw.size) {
                for (local in raw) {
                    val key = fileKeyOf(local)
                    if (seen.add(key)) {
                        add(key to local)
                    }
                }
            }
        }
    }
}
