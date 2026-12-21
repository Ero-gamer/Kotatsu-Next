package org.koitharu.kotatsu.stats.ui

import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import org.koitharu.kotatsu.core.ui.BaseViewModel
import org.koitharu.kotatsu.core.util.ext.MutableEventFlow
import org.koitharu.kotatsu.core.util.ext.call
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.stats.data.StatsRepository
import org.koitharu.kotatsu.stats.ui.compose.StatsRange
import org.koitharu.kotatsu.stats.ui.compose.StatsUiState
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val repository: StatsRepository,
    favouritesRepository: FavouritesRepository,
) : BaseViewModel() {

    val onStatsCleared = MutableEventFlow<Unit>()
    val uiState = MutableStateFlow(emptyStatsState(StatsRange.MONTH))

    private val range = MutableStateFlow(StatsRange.MONTH)
    private val selectedCategories = MutableStateFlow<Set<Long>>(emptySet())
    private val refreshTrigger = MutableStateFlow(0)

    init {
        launchJob(Dispatchers.Default) {
            combine(
                range,
                selectedCategories,
                favouritesRepository.observeCategories(),
                refreshTrigger,
            ) { currentRange, selected, categories, _ ->
                Triple(currentRange, selected, categories)
            }.collectLatest { (currentRange, selected, categories) ->
                uiState.value = withLoading {
                    repository.getBentoStats(currentRange, categories, selected)
                }
            }
        }
    }

    fun selectRange(newRange: StatsRange) {
        range.value = newRange
    }

    fun toggleCategory(categoryId: Long) {
        val snapshot = selectedCategories.value.toMutableSet()
        if (!snapshot.add(categoryId)) {
            snapshot.remove(categoryId)
        }
        selectedCategories.value = snapshot
    }

    fun clearCategories() {
        selectedCategories.value = emptySet()
    }

    suspend fun findManga(mangaId: Long): Manga? = repository.findManga(mangaId)

    fun refresh() {
        refreshTrigger.value++
    }

    fun clearStats() {
        launchLoadingJob(Dispatchers.Default) {
            repository.clearStats()
            refreshTrigger.value++
            onStatsCleared.call(Unit)
        }
    }

    private fun emptyStatsState(range: StatsRange): StatsUiState {
        val today = LocalDate.now()
        return StatsUiState(
            range = range,
            today = today,
            spanDays = range.days.coerceAtMost(365),
            categories = emptyList(),
            totalMinutes = 0,
            previousMinutes = null,
            pagesRead = 0,
            chaptersRead = 0,
            seriesCount = 0,
            sessions = 0,
            currentStreak = 0,
            longestStreak = 0,
            days = emptyList(),
            hourlyMinutes = List(24) { 0 },
            topSeries = emptyList(),
            otherMinutes = 0,
            genres = emptyList(),
            isLoading = true,
        )
    }
}
