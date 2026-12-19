package org.koitharu.kotatsu.scrobbling.common.domain

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.util.ext.printStackTraceDebug
import org.koitharu.kotatsu.core.util.ext.processLifecycleScope
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.findById
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerManga
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Links an unlinked manga on every connected tracker while the user reads it. Only a confident,
 * unique title match is linked (and synced without lowering tracker progress); anything else is left
 * alone, and is not searched again for a while so reading never turns into a stream of tracker requests.
 */
@Singleton
class AutoTrackUseCase @Inject constructor(
    private val db: MangaDatabase,
    private val settings: AppSettings,
    private val scrobblers: Set<@JvmSuppressWildcards Scrobbler>,
) {

    private val inFlight = ConcurrentHashMap.newKeySet<Pair<Int, Long>>()

    /** When a manga was last tried on a tracker, and how long to wait before trying again. */
    private val retryNotBefore = ConcurrentHashMap<Pair<Int, Long>, Long>()

    /** The newest chapter read while a search for the same manga was still running. */
    private val pendingChapter = ConcurrentHashMap<Pair<Int, Long>, Int>()

    /** Fire-and-forget: call after the reading history is persisted. */
    fun onChapterReadAsync(manga: Manga, chapterId: Long) {
        if (!settings.isAutoTrackEnabled) return
        val connected = scrobblers.filter { it.isEnabled }
        if (connected.isEmpty()) return
        val chapter = resolveChapterNumber(manga, chapterId)
        processLifecycleScope.launch(Dispatchers.Default) {
            for (scrobbler in connected) {
                runCatchingCancellable {
                    process(manga, chapter, scrobbler)
                }.onFailure { it.printStackTraceDebug() }
            }
        }
    }

    /**
     * After a tracker import: links each imported manga on every other connected tracker, and brings a
     * lagging already-linked tracker up to the imported progress without ever lowering it.
     */
    fun trackImportedBatchAsync(items: List<Pair<Manga, Int>>) {
        if (items.isEmpty() || !settings.isAutoTrackEnabled) return
        val connected = scrobblers.filter { it.isEnabled }
        if (connected.isEmpty()) return
        // One job per manga with the highest progress, so two rows for it can never race each other.
        // The titles of the dropped rows are kept as aliases, so the tracker search can still match them.
        val merged = items.groupBy { it.first.id }.values.map { rows ->
            val best = rows.maxBy { it.second }
            if (rows.size == 1) {
                best
            } else {
                val titles = rows.flatMap { listOf(it.first.title) + it.first.altTitles }.toSet() - best.first.title
                best.first.copy(altTitles = titles) to best.second
            }
        }
        processLifecycleScope.launch(Dispatchers.Default) {
            val semaphore = Semaphore(IMPORT_PARALLELISM)
            coroutineScope {
                for ((manga, chaptersRead) in merged) {
                    for (scrobbler in connected) {
                        launch {
                            semaphore.withPermit {
                                runCatchingCancellable {
                                    syncImported(manga, chaptersRead, scrobbler)
                                }.onFailure { it.printStackTraceDebug() }
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun syncImported(manga: Manga, chaptersRead: Int, scrobbler: Scrobbler) {
        val existing = db.getScrobblingDao().find(scrobbler.scrobblerService.id, manga.id)
        if (existing == null) {
            process(manga, chaptersRead, scrobbler)
        } else if (chaptersRead > existing.chapter) {
            scrobbler.linkAndSyncNonDowngrading(manga.id, existing.targetId, chaptersRead)
        }
    }

    private suspend fun process(manga: Manga, chapter: Int, scrobbler: Scrobbler) {
        val service = scrobbler.scrobblerService
        val key = service.id to manga.id
        if (settings.isAutoTrackDeclined(service.id, manga.id)) return
        val now = SystemClock.elapsedRealtime()
        if (now < (retryNotBefore[key] ?: 0L)) return
        if (!inFlight.add(key)) {
            pendingChapter.merge(key, chapter) { old, new -> maxOf(old, new) }
            return
        }
        try {
            if (db.getScrobblingDao().find(service.id, manga.id) != null) {
                // already linked: history updates arrive often, so do not ask the database every time
                retryNotBefore[key] = now + NO_MATCH_COOLDOWN_MS
                return
            }
            val match = try {
                findMatch(manga, scrobbler)
            } catch (e: Exception) {
                // a rate limit or an outage: back off for a short while, and rethrow for the log
                retryNotBefore[key] = now + ERROR_COOLDOWN_MS
                throw e
            }
            if (match == null) {
                retryNotBefore[key] = now + NO_MATCH_COOLDOWN_MS
                return
            }
            try {
                val latest = pendingChapter.remove(key)?.coerceAtLeast(chapter) ?: chapter
                scrobbler.linkAndSyncNonDowngrading(manga.id, match.id, latest)
                // the user may have unlinked it while the request was running: that choice wins
                if (settings.isAutoTrackDeclined(service.id, manga.id) &&
                    db.getScrobblingDao().find(service.id, manga.id) != null
                ) {
                    scrobbler.unregisterScrobbling(manga.id)
                }
            } catch (e: Exception) {
                // a failed tracker write must not be retried on every history update
                retryNotBefore[key] = now + ERROR_COOLDOWN_MS
                throw e
            }
        } finally {
            pendingChapter.remove(key)
            inFlight.remove(key)
        }
    }

    private suspend fun findMatch(manga: Manga, scrobbler: Scrobbler): ScrobblerManga? {
        val merged = LinkedHashMap<Long, ScrobblerManga>()
        for (query in TrackerTitleMatcher.buildSearchQueries(manga.title, manga.altTitles)) {
            for (candidate in scrobbler.findManga(query, 0)) {
                merged.putIfAbsent(candidate.id, candidate)
            }
        }
        // every query is read before deciding, so a rival found by a later query can still make it ambiguous
        val result = TrackerTitleMatcher.match(manga.title, manga.altTitles, merged.values.toList())
        return (result as? TrackerTitleMatcher.MatchResult.Exact)?.match
    }

    companion object {

        private const val NO_MATCH_COOLDOWN_MS = 6 * 60 * 60 * 1000L
        private const val ERROR_COOLDOWN_MS = 15 * 60 * 1000L
        private const val IMPORT_PARALLELISM = 3

        fun resolveChapterNumber(manga: Manga, chapterId: Long): Int {
            val chapters = manga.chapters ?: return 0
            val chapter = chapters.findById(chapterId) ?: return 0
            return if (chapter.number > 0f) {
                chapter.number.toInt()
            } else {
                chapters.filter { it.branch == chapter.branch }.indexOf(chapter) + 1
            }
        }
    }
}
