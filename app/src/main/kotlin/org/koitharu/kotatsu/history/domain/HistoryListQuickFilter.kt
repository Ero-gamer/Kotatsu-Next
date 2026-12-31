package org.koitharu.kotatsu.history.domain

import org.koitharu.kotatsu.core.os.NetworkState
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.list.domain.MangaListQuickFilter
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.MangaState
import javax.inject.Inject

class HistoryListQuickFilter @Inject constructor(
    private val settings: AppSettings,
    private val repository: HistoryRepository,
    networkState: NetworkState,
) : MangaListQuickFilter(settings) {

    init {
        setFilterOption(ListFilterOption.Downloaded, !networkState.value)
    }

    override suspend fun getAvailableFilterOptions(): List<ListFilterOption> = buildList {
        add(ListFilterOption.Downloaded)
        if (settings.isTrackerEnabled) {
            add(ListFilterOption.Macro.NEW_CHAPTERS)
        }
        add(ListFilterOption.Macro.COMPLETED)
        add(ListFilterOption.Macro.FAVORITE)
        add(ListFilterOption.NOT_FAVORITE)
        if (!settings.isNsfwContentDisabled) {
            add(ListFilterOption.Macro.NSFW)
        }
        add(ListFilterOption.ContentType(ContentType.MANGA))
        add(ListFilterOption.ContentType(ContentType.MANHWA))
        add(ListFilterOption.ContentType(ContentType.MANHUA))
        add(ListFilterOption.State(MangaState.ONGOING))
        add(ListFilterOption.State(MangaState.FINISHED))
        val states = repository.getStates()
        ListFilterOption.State.RARE.filter { it.name in states }.mapTo(this) {
            ListFilterOption.State(it)
        }
        repository.getPopularTags(3).mapTo(this) {
            ListFilterOption.Tag(it)
        }
        repository.getPopularSources(3).mapTo(this) {
            ListFilterOption.Source(it)
        }
    }
}
