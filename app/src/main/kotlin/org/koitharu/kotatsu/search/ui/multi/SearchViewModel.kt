package org.koitharu.kotatsu.search.ui.multi

import androidx.collection.ArraySet
import androidx.collection.LongSet
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.model.LocalMangaSource
import org.koitharu.kotatsu.core.model.UnknownMangaSource
import org.koitharu.kotatsu.core.model.isNsfw
import org.koitharu.kotatsu.core.model.unwrap
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.ListMode
import org.koitharu.kotatsu.core.ui.BaseViewModel
import org.koitharu.kotatsu.core.util.ext.printStackTraceDebug
import org.koitharu.kotatsu.core.util.ext.toLocale
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import org.koitharu.kotatsu.explore.data.SourcePresetsRepository
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.list.domain.MangaListMapper
import org.koitharu.kotatsu.list.ui.model.ButtonFooter
import org.koitharu.kotatsu.list.ui.model.EmptyState
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.list.ui.model.LoadingFooter
import org.koitharu.kotatsu.list.ui.model.LoadingState
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.parsers.model.MangaState
import org.koitharu.kotatsu.parsers.model.ParserMangaSource
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.search.domain.SearchKind
import org.koitharu.kotatsu.search.domain.SearchV2Helper
import java.net.SocketTimeoutException
import java.util.Locale
import javax.inject.Inject

private const val MAX_PARALLELISM = 4
private const val SOURCE_TIMEOUT = 25_000L
private const val RESULTS_DEBOUNCE = 120L

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val mangaListMapper: MangaListMapper,
    private val searchHelperFactory: SearchV2Helper.Factory,
    private val sourcesRepository: MangaSourcesRepository,
    private val historyRepository: HistoryRepository,
    private val favouritesRepository: FavouritesRepository,
    private val settings: AppSettings,
    private val presetsRepository: SourcePresetsRepository,
) : BaseViewModel() {

    val query = savedStateHandle.get<String>(AppRouter.KEY_QUERY).orEmpty()
    val kind = savedStateHandle.get<SearchKind>(AppRouter.KEY_KIND) ?: SearchKind.SIMPLE

    private var includeDisabledSources = MutableStateFlow(false)
    private var pinnedOnly = MutableStateFlow(false)

    /** Opened by "Find similar": searches the sources chosen for it in settings and remembers "hide empty". */
    val isSimilar = savedStateHandle.get<Boolean>(AppRouter.KEY_SIMILAR) ?: false
    private val similarExcluded: Set<String> = if (isSimilar) settings.similarExcludedSources else emptySet()

    /** Find similar searches the enabled sources minus the excluded ones; "pinned only" is not applied to them. */
    val isCustomSimilar: Boolean get() = isSimilar
    private var hideEmpty = MutableStateFlow(isSimilar && settings.isSimilarHideEmpty)
    val isHideEmpty: Boolean get() = hideEmpty.value
    private val results = MutableStateFlow<List<SearchResultsListModel>>(emptyList())
    private val _selectedStates = MutableStateFlow<Set<MangaState>>(
        savedStateHandle.get<ArrayList<String>>(AppRouter.KEY_SEARCH_STATES).orEmpty().mapTo(HashSet()) { MangaState.valueOf(it) },
    )
    val selectedStates: StateFlow<Set<MangaState>> = _selectedStates.asStateFlow()

    private val _selectedTypes = MutableStateFlow<Set<ContentType>>(
        savedStateHandle.get<ArrayList<String>>(AppRouter.KEY_SEARCH_TYPES).orEmpty().mapTo(HashSet()) { ContentType.valueOf(it) },
    )
    val selectedTypes: StateFlow<Set<ContentType>> = _selectedTypes.asStateFlow()

    /** Sources a sweep has started on, so a state change can re-query the ones that filter server-side. */
    private val sweptSources = java.util.concurrent.CopyOnWriteArrayList<MangaSource>()

    private var searchJob: Job? = null
    private var stateRefreshJob: Job? = null

    @OptIn(FlowPreview::class)
    val list: StateFlow<List<ListModel>> = combine(
        // many sources answer in a burst: merge those updates into one redraw. Results and the loading flag are
        // debounced together, so the end of loading is never drawn before the last results (it goes at once).
        combine(results, isLoading.dropWhile { !it }) { list, loading -> list to loading }
            .debounce { (list, loading) -> if (!loading || list.size <= 1) 0L else RESULTS_DEBOUNCE },
        includeDisabledSources,
        hideEmpty,
        _selectedStates,
        _selectedTypes,
    ) { (list, loading), includeDisabled, hideEmptyVal, states, types ->
        val stateFiltered = filterResultsByStates(filterResultsByTypes(list, types), states)
        val filteredList = if (hideEmptyVal) {
            stateFiltered.filter { it.list.isNotEmpty() }
        } else {
            stateFiltered
        }
        when {
            filteredList.isEmpty() -> listOf(
                when {
                    loading -> LoadingState()

                    else -> EmptyState(
                        icon = R.drawable.ic_empty_common,
                        textPrimary = R.string.nothing_found,
                        textSecondary = R.string.text_search_holder_secondary,
                        // a disabled source may still have a match
                        actionStringRes = if (includeDisabled || isCustomSimilar || pinnedOnly.value) {
                            0
                        } else {
                            R.string.search_disabled_sources
                        },
                    )
                },
            )

            loading -> filteredList + LoadingFooter()

            includeDisabled || isCustomSimilar -> filteredList

            else -> filteredList + ButtonFooter(R.string.search_disabled_sources)
        }
    }.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, listOf(LoadingState()))

    init {
        doSearch()
    }

    fun getItems(ids: LongSet): Set<Manga> {
        val snapshot = results.value
        val result = ArraySet<Manga>(ids.size)
        snapshot.forEach { x ->
            for (item in x.list) {
                if (item.id in ids) {
                    result.add(item.manga)
                }
            }
        }
        return result
    }

    fun retry() {
        searchJob?.cancel()
        stateRefreshJob?.cancel()
        sweptSources.clear()
        results.value = emptyList()
        includeDisabledSources.value = false
        doSearch()
    }

    fun setPinnedOnly(value: Boolean) {
        if (pinnedOnly.value != value) {
            pinnedOnly.value = value
            retry()
        }
    }

    fun setHideEmpty(value: Boolean) {
        hideEmpty.value = value
        if (isSimilar) settings.isSimilarHideEmpty = value
    }

    fun toggleState(state: MangaState) {
        val updated = _selectedStates.updateAndGet { current ->
            if (state in current) current - state else current + state
        }
        savedStateHandle[AppRouter.KEY_SEARCH_STATES] = updated.mapTo(ArrayList()) { it.name }
        refreshFilterCapableSources(updated)
    }

    fun toggleType(type: ContentType) {
        val updated = _selectedTypes.updateAndGet { if (type in it) it - type else it + type }
        savedStateHandle[AppRouter.KEY_SEARCH_TYPES] = updated.mapTo(ArrayList()) { it.name }
    }

    /** Re-asks the sources that can combine a state with the query, so the filter is not limited to page one. */
    private fun refreshFilterCapableSources(states: Set<MangaState>) {
        val snapshot = sweptSources.toList()
        if (snapshot.isEmpty()) return
        val prevRefresh = stateRefreshJob
        stateRefreshJob = launchLoadingJob(Dispatchers.Default) {
            prevRefresh?.cancelAndJoin()
            val capable = snapshot.filter { source ->
                runCatchingCancellable { searchHelperFactory.create(source).supportsStateFilter(kind) }
                    .getOrDefault(false)
            }
            val semaphore = Semaphore(MAX_PARALLELISM)
            capable.map { source ->
                launch {
                    semaphore.withPermit {
                        replaceSourceResult(source, searchSource(source, states))
                    }
                }
            }.joinAll()
        }
    }

    private fun replaceSourceResult(source: MangaSource, item: SearchResultsListModel?) {
        results.update { current ->
            val without = current.filterNot { it.titleResId == 0 && it.source == source }
            if (item != null) without + item else without
        }
    }

    fun continueSearch() {
        if (includeDisabledSources.value) {
            return
        }
        val prevJob = searchJob
        searchJob = launchLoadingJob(Dispatchers.Default) {
            includeDisabledSources.value = true
            prevJob?.join()
            val sources = if (pinnedOnly.value) {
                emptyList()
            } else {
                sourcesRepository.getDisabledSources()
                    .sortedByDescending { it.priority() }
            }
            val states = _selectedStates.value
            sweptSources.addAll(sources)
            val semaphore = Semaphore(MAX_PARALLELISM)
            sources.map { source ->
                launch {
                    semaphore.withPermit {
                        appendResult(searchSource(source, states))
                    }
                }
            }.joinAll()
        }
    }

    private fun doSearch() {
        val prevJob = searchJob
        searchJob = launchLoadingJob(Dispatchers.Default) {
            prevJob?.cancelAndJoin()
            // an older sweep or refresh can still write between cancel() and its end: wait for both, then reset
            stateRefreshJob?.cancelAndJoin()
            sweptSources.clear()
            results.value = emptyList()
            // With sources picked for "Find similar", only those are searched (the title would just match itself
            // in history, favourites and the library).
            val custom = isCustomSimilar
            if (!custom) {
                appendResult(searchHistory())
                appendResult(searchFavorites())
                appendResult(searchLocal())
            }
            val sources = if (custom) {
                getSimilarSources()
            } else {
                getPresetSourcesOrDefault()
            }
            val states = _selectedStates.value
            sweptSources.addAll(sources)
            val semaphore = Semaphore(MAX_PARALLELISM)
            sources.map { source ->
                launch {
                    semaphore.withPermit {
                        appendResult(searchSource(source, states))
                    }
                }
            }.joinAll()
        }
    }

    // impl

    private suspend fun searchSource(
        source: MangaSource,
        states: Set<MangaState> = _selectedStates.value,
    ): SearchResultsListModel? = runCatchingCancellable {
        val searchHelper = searchHelperFactory.create(source)
        // A hung source must not hold one of the parallel slots forever (the rest of the queue would never start).
        // The request runs detached: a stalled body read is blocking and cannot be cancelled in place, so the slot
        // is freed at the deadline and the request is left to end on its own (network timeout) in the background.
        val request = viewModelScope.async(Dispatchers.IO) { searchHelper(query, kind, states) }
        try {
            // the helper itself may return null (unsupported filter / nothing found): box it, only a timeout is null
            val answer = withTimeoutOrNull(SOURCE_TIMEOUT) { listOf(request.await()) }
                ?: throw SocketTimeoutException("Source ${source.name} did not answer in ${SOURCE_TIMEOUT / 1000}s")
            answer.single()
        } finally {
            if (!request.isCompleted) request.cancel()
        }
    }.fold(
        onSuccess = { result ->
            if (result == null || result.manga.isEmpty()) {
                null
            } else {
                val list = mangaListMapper.toListModelList(
                    manga = result.manga,
                    mode = ListMode.GRID,
                )
                SearchResultsListModel(
                    titleResId = 0,
                    source = source,
                    list = list,
                    error = null,
                    listFilter = result.listFilter,
                    sortOrder = result.sortOrder,
                )
            }
        },
        onFailure = { error ->
            error.printStackTraceDebug()
            if (source is ParserMangaSource && source.isBroken) {
                null
            } else {
                SearchResultsListModel(0, source, null, null, emptyList(), error)
            }
        },
    )

    private suspend fun searchHistory(): SearchResultsListModel? = runCatchingCancellable {
        historyRepository.search(query, kind, Int.MAX_VALUE)
    }.fold(
        onSuccess = { result ->
            if (result.isNotEmpty()) {
                SearchResultsListModel(
                    titleResId = R.string.history,
                    source = UnknownMangaSource,
                    list = mangaListMapper.toListModelList(manga = result, mode = ListMode.GRID),
                    error = null,
                    listFilter = null,
                    sortOrder = null,
                )
            } else {
                null
            }
        },
        onFailure = { error ->
            SearchResultsListModel(
                titleResId = R.string.history,
                source = UnknownMangaSource,
                list = emptyList(),
                error = error,
                listFilter = null,
                sortOrder = null,
            )
        },
    )

    private suspend fun searchFavorites(): SearchResultsListModel? = runCatchingCancellable {
        favouritesRepository.search(query, kind, Int.MAX_VALUE)
    }.fold(
        onSuccess = { result ->
            if (result.isNotEmpty()) {
                SearchResultsListModel(
                    titleResId = R.string.favourites,
                    source = UnknownMangaSource,
                    list = mangaListMapper.toListModelList(
                        manga = result,
                        mode = ListMode.GRID,
                        flags = MangaListMapper.NO_FAVORITE,
                    ),
                    error = null,
                    listFilter = null,
                    sortOrder = null,
                )
            } else {
                null
            }
        },
        onFailure = { error ->
            SearchResultsListModel(
                titleResId = R.string.favourites,
                source = UnknownMangaSource,
                list = emptyList(),
                error = error,
                listFilter = null,
                sortOrder = null,
            )
        },
    )

    private suspend fun searchLocal(): SearchResultsListModel? = runCatchingCancellable {
        searchHelperFactory.create(LocalMangaSource).invoke(query, kind)
    }.fold(
        onSuccess = { result ->
            if (!result?.manga.isNullOrEmpty()) {
                SearchResultsListModel(
                    titleResId = 0,
                    source = LocalMangaSource,
                    list = mangaListMapper.toListModelList(
                        manga = result.manga,
                        mode = ListMode.GRID,
                        flags = MangaListMapper.NO_SAVED,
                    ),
                    error = null,
                    listFilter = result.listFilter,
                    sortOrder = result.sortOrder,
                )
            } else {
                null
            }
        },
        onFailure = { error ->
            SearchResultsListModel(
                titleResId = 0,
                source = LocalMangaSource,
                list = emptyList(),
                error = error,
                listFilter = null,
                sortOrder = null,
            )
        },
    )

    private fun appendResult(item: SearchResultsListModel?) {
        if (item == null) return
        // a state refresh may have put this source's newer row in already: do not add the stale one beside it
        results.update { current ->
            val isStale = item.titleResId == 0 && current.any { it.titleResId == 0 && it.source == item.source }
            if (isStale) current else current + item
        }
    }

    private fun MangaSource.priority(): Int {
        var res = 0
        if (this is ParserMangaSource && locale.toLocale() == Locale.getDefault()) res += 2
        return res
    }

    private suspend fun getSimilarSources(): List<MangaSource> {
        val skipNsfw = settings.isNsfwContentDisabled
        return sourcesRepository.getEnabledSources().filter {
            it.unwrap() is ParserMangaSource && it.name !in similarExcluded && (!skipNsfw || !it.isNsfw())
        }
    }

    private suspend fun getPresetSourcesOrDefault(): List<MangaSource> {
        val presetId = settings.activeSourcePresetId
        if (presetId != 0L) {
            val preset = presetsRepository.getById(presetId)
            if (preset != null) {
                if (preset.sources.isEmpty()) return emptyList()
                val skipNsfw = settings.isNsfwContentDisabled
                val names = preset.sources.toSet()
                return sourcesRepository.allMangaSources.filter { source ->
                    source.name in names && (!skipNsfw || !source.isNsfw())
                }
            }
        }
        return if (pinnedOnly.value) {
            sourcesRepository.getPinnedSources().toList()
        } else {
            sourcesRepository.getEnabledSources()
        }
    }

    /**
     * Keeps only manga in the selected states. Rows a source already filtered server-side for exactly these
     * states also keep manga whose state is unknown, since the source vouched for them.
     */
    private fun filterResultsByStates(
        rows: List<SearchResultsListModel>,
        states: Set<MangaState>,
    ): List<SearchResultsListModel> {
        if (states.isEmpty()) return rows
        return rows.mapNotNull { row ->
            // a failed source stays visible: hiding it would read as "nothing found"
            if (row.error != null && row.list.isEmpty()) return@mapNotNull row
            val serverApplied = row.listFilter?.states.orEmpty()
            val isServerFiltered = serverApplied.isNotEmpty() && states.containsAll(serverApplied)
            val items = row.list.filter { item ->
                val st = item.manga.state
                if (isServerFiltered) st == null || st in states else st in states
            }
            if (items.isEmpty()) null else row.copy(list = items)
        }
    }

    /** A source row is kept or dropped whole; a library row mixes sources, so its items are checked one by one. */
    private fun filterResultsByTypes(
        rows: List<SearchResultsListModel>,
        types: Set<ContentType>,
    ): List<SearchResultsListModel> {
        if (types.isEmpty()) return rows
        fun MangaSource.matches() = (unwrap() as? ParserMangaSource)?.contentType in types
        return rows.mapNotNull { row ->
            // a failed source stays visible, and downloads have no source type to judge them by
            if ((row.error != null && row.list.isEmpty()) || row.source == LocalMangaSource) return@mapNotNull row
            if (row.titleResId == 0) {
                row.takeIf { it.source.matches() }
            } else {
                // downloads have no source type, in a library row as much as in their own
                val items = row.list.filter { it.manga.source == LocalMangaSource || it.manga.source.matches() }
                if (items.isEmpty()) null else row.copy(list = items)
            }
        }
    }
}
