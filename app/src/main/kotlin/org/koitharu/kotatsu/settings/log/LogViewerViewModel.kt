package org.koitharu.kotatsu.settings.log

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.core.log.AppLog
import org.koitharu.kotatsu.core.log.LogEntry
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TreeSet

class LogRow(val level: Int, val text: String)

class LogViewState(val rows: List<LogRow>, val tags: List<String>)

data class LogFilter(
    val query: String = "",
    val minLevel: Int = Log.VERBOSE,
    val tags: Set<String> = emptySet(),
    val previous: Boolean = false,
    val refresh: Int = 0,
)

class LogViewerViewModel : ViewModel() {

    val filter = MutableStateFlow(LogFilter())

    // Lines of the files are read once per request: the files change with every flush
    private var fileCache: List<LogEntry>? = null
    private var fileCacheRefresh = -1
    private var fileCacheRevision = -1L

    val state: StateFlow<LogViewState> = combine(filter, revisions()) { f, _ -> f }
        .map { build(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LogViewState(emptyList(), emptyList()))

    suspend fun clearLogs() {
        withContext(Dispatchers.IO) { AppLog.clear() }
        filter.update { it.copy(refresh = it.refresh + 1) }
    }

    private fun revisions() = flow {
        while (true) {
            emit(AppLog.revision())
            delay(POLL_MS)
        }
    }.distinctUntilChanged()

    private fun build(f: LogFilter): LogViewState {
        val source = if (f.previous) {
            val revision = AppLog.revision()
            // Lines flushed while the previous logs are open must show up: re-read when the log has moved on
            if (fileCache == null || fileCacheRefresh != f.refresh || fileCacheRevision != revision) {
                fileCache = AppLog.readFiles()
                fileCacheRefresh = f.refresh
                fileCacheRevision = revision
            }
            fileCache.orEmpty()
        } else {
            fileCache = null
            AppLog.snapshot()
        }
        val terms = f.query.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        val include = terms.filterNot { it.startsWith('-') }
        val exclude = terms.filter { it.length > 1 && it.startsWith('-') }.map { it.substring(1) }
        val clock = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        val tags = TreeSet<String>()
        val rows = ArrayList<LogRow>()
        for (e in source) {
            tags.add(e.tag)
            if (e.level < f.minLevel) continue
            if (f.tags.isNotEmpty() && e.tag !in f.tags) continue
            if (include.isNotEmpty() && !include.all { e.matches(it) }) continue
            if (exclude.isNotEmpty() && exclude.any { e.matches(it) }) continue
            val stamp = e.stamp ?: clock.format(e.time)
            rows.add(LogRow(e.level, "$stamp ${e.letter}/${e.tag}: ${e.msg}"))
        }
        return LogViewState(rows, tags.toList())
    }

    private fun LogEntry.matches(term: String) = msg.contains(term, ignoreCase = true) || tag.contains(term, ignoreCase = true)

    private companion object {

        const val POLL_MS = 700L
        val WHITESPACE = Regex("\\s+")
    }
}
