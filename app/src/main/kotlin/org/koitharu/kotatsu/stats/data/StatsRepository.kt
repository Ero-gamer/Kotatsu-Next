package org.koitharu.kotatsu.stats.data

import android.content.Context
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.toManga
import org.koitharu.kotatsu.core.model.FavouriteCategory
import org.koitharu.kotatsu.core.model.MangaSource
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.observeAsFlow
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.stats.ui.compose.CategoryChip
import org.koitharu.kotatsu.stats.ui.compose.DayActivity
import org.koitharu.kotatsu.stats.ui.compose.StatsRange
import org.koitharu.kotatsu.stats.ui.compose.StatsUiState
import org.koitharu.kotatsu.stats.ui.compose.TopSeriesItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.NavigableMap
import java.util.TreeMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.math.roundToInt

class StatsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: AppSettings,
    private val db: MangaDatabase,
) {

    suspend fun getTimePerPage(mangaId: Long): Long = db.withTransaction {
        val dao = db.getStatsDao()
        val pages = dao.getReadPagesCount(mangaId)
        val time = if (pages >= 10) {
            dao.getAverageTimePerPage(mangaId)
        } else {
            dao.getAverageTimePerPage()
        }
        time
    }

    suspend fun getTotalPagesRead(mangaId: Long): Int = db.getStatsDao().getReadPagesCount(mangaId)

    suspend fun getMangaTimeline(mangaId: Long): NavigableMap<Long, Int> {
        val entities = db.getStatsDao().findAll(mangaId)
        val map = TreeMap<Long, Int>()
        for (e in entities) {
            map[e.startedAt] = e.pages
        }
        return map
    }

    suspend fun clearStats() {
        db.getStatsDao().clear()
    }

    suspend fun getBentoStats(
        range: StatsRange,
        categories: List<FavouriteCategory>,
        selectedCategories: Set<Long>,
    ): StatsUiState {
        val dao = db.getStatsDao()
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val fromMillis = range.fromMillis(now)

        val rows = dao.getSessionRows(fromMillis, null, selectedCategories)
        val previousMinutes = if (range == StatsRange.ALL) {
            null
        } else {
            val spanMs = TimeUnit.DAYS.toMillis(range.days.toLong())
            val prevRows = dao.getSessionRows((fromMillis - spanMs).coerceAtLeast(0L), fromMillis, selectedCategories)
            (prevRows.sumOf { it.duration } / 60_000L).toInt()
        }

        val totalDurationMs = rows.sumOf { it.duration }
        val totalMinutes = if (totalDurationMs > 0L) {
            (totalDurationMs / 60_000L).toInt().coerceAtLeast(1)
        } else {
            0
        }
        val pagesRead = rows.sumOf { it.pages }
        val sessionsCount = rows.size

        // Last 84 days activity (for lastSevenDays bars & streak dots)
        val days84Start = today.minusDays(83).atStartOfDay(zone).toInstant().toEpochMilli()
        val recentRows = if (fromMillis <= days84Start) {
            rows
        } else {
            dao.getSessionRows(days84Start, null, selectedCategories)
        }
        val byDateDuration = HashMap<LocalDate, Long>()
        val byDatePages = HashMap<LocalDate, Int>()
        val hourlyMs = LongArray(24)
        for (r in recentRows) {
            val zdt = Instant.ofEpochMilli(r.startedAt).atZone(zone)
            val d = zdt.toLocalDate()
            byDateDuration[d] = (byDateDuration[d] ?: 0L) + r.duration
            byDatePages[d] = (byDatePages[d] ?: 0) + r.pages
        }
        for (r in rows) {
            val hour = Instant.ofEpochMilli(r.startedAt).atZone(zone).hour
            hourlyMs[hour] += r.duration
        }
        val days = List(84) { i ->
            val date = today.minusDays((83 - i).toLong())
            DayActivity(
                date = date,
                minutes = ((byDateDuration[date] ?: 0L) / 60_000L).toInt(),
                pages = byDatePages[date] ?: 0,
            )
        }

        // Streaks from all recorded reading dates
        val allTimestamps = dao.getSessionTimestamps(selectedCategories)
        val activeDates = allTimestamps.mapTo(HashSet()) { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        var currentStreak = 0
        var cursor = if (today in activeDates) today else today.minusDays(1)
        while (cursor in activeDates) {
            currentStreak++
            cursor = cursor.minusDays(1)
        }
        var longestStreak = 0
        if (activeDates.isNotEmpty()) {
            val sortedDates = activeDates.sorted()
            var run = 1
            longestStreak = 1
            for (i in 1 until sortedDates.size) {
                if (sortedDates[i] == sortedDates[i - 1].plusDays(1)) {
                    run++
                    if (run > longestStreak) longestStreak = run
                } else {
                    run = 1
                }
            }
        }

        // Group sessions by manga for Top Series
        val byManga = LinkedHashMap<Long, MutableList<StatsSessionRow>>()
        for (r in rows) {
            byManga.getOrPut(r.mangaId) { ArrayList() }.add(r)
        }
        val allSeries = byManga.entries.map { (mangaId, group) ->
            val first = group.first()
            val durationMin = (group.sumOf { it.duration } / 60_000L).toInt()
                .coerceAtLeast(if (group.isNotEmpty()) 1 else 0)
            val pages = group.sumOf { it.pages }
            val mangaSrc = MangaSource(first.source)
            val sourceTitle = runCatching { mangaSrc.getTitle(context) }.getOrDefault(first.source)
            val progress = first.historyPercent.coerceIn(0f, 1f)
            val estChapters = if (first.chapters > 0 && progress > 0f) {
                (first.chapters * progress).roundToInt().coerceAtLeast(1)
            } else {
                (pages / 18).coerceAtLeast(if (pages > 0) 1 else 0)
            }
            TopSeriesItem(
                mangaId = mangaId,
                title = first.title.ifBlank { "#$mangaId" },
                source = sourceTitle,
                coverUrl = first.coverUrl.takeIf { it.isNotBlank() },
                minutes = durationMin,
                pagesRead = pages,
                chaptersRead = estChapters,
                progress = progress,
                isFinished = progress >= 0.99f,
                mangaSource = mangaSrc,
            )
        }.sortedByDescending { it.minutes }

        val totalChaptersRead = allSeries.sumOf { it.chaptersRead }
        val spanDays = if (range == StatsRange.ALL) {
            val firstTs = allTimestamps.firstOrNull()
            if (firstTs != null) {
                val firstDate = Instant.ofEpochMilli(firstTs).atZone(zone).toLocalDate()
                (today.toEpochDay() - firstDate.toEpochDay() + 1).toInt().coerceAtLeast(1)
            } else {
                1
            }
        } else {
            range.days
        }

        return StatsUiState(
            range = range,
            today = today,
            spanDays = spanDays,
            categories = categories.map { CategoryChip(it.id, it.title, it.id in selectedCategories) },
            totalMinutes = totalMinutes,
            previousMinutes = previousMinutes,
            pagesRead = pagesRead,
            chaptersRead = totalChaptersRead,
            seriesCount = allSeries.size,
            sessions = sessionsCount,
            currentStreak = currentStreak,
            longestStreak = longestStreak,
            days = days,
            hourlyMinutes = hourlyMs.map { (it / 60_000L).toInt() },
            topSeries = allSeries,
            otherMinutes = 0,
            genres = emptyList(),
        )
    }

    suspend fun findManga(mangaId: Long): Manga? {
        return db.getMangaDao().find(mangaId)?.toManga()
    }

    fun observeHasStats(mangaId: Long): Flow<Boolean> = settings.observeAsFlow(AppSettings.KEY_STATS_ENABLED) {
        isStatsEnabled
    }.flatMapLatest { isEnabled ->
        if (isEnabled) {
            db.getStatsDao().observeRowCount(mangaId).map { it > 0 }
        } else {
            flowOf(false)
        }
    }.distinctUntilChanged()
}
