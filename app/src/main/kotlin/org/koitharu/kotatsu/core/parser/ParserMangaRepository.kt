package org.koitharu.kotatsu.core.parser

import kotlinx.coroutines.Dispatchers
import okhttp3.Interceptor
import okhttp3.Response
import org.koitharu.kotatsu.core.cache.MemoryContentCache
import org.koitharu.kotatsu.core.exceptions.CloudFlareProtectedException
import org.koitharu.kotatsu.core.exceptions.InteractiveActionRequiredException
import org.koitharu.kotatsu.core.exceptions.ProxyConfigException
import org.koitharu.kotatsu.core.log.AppLog
import org.koitharu.kotatsu.core.prefs.SourceSettings
import org.koitharu.kotatsu.core.util.ext.isOfflinePageUrl
import org.koitharu.kotatsu.parsers.MangaParser
import org.koitharu.kotatsu.parsers.MangaParserAuthProvider
import org.koitharu.kotatsu.parsers.config.ConfigKey
import org.koitharu.kotatsu.parsers.exception.AuthRequiredException
import org.koitharu.kotatsu.parsers.exception.TooManyRequestExceptions
import org.koitharu.kotatsu.parsers.model.Favicons
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.model.MangaListFilter
import org.koitharu.kotatsu.parsers.model.MangaListFilterCapabilities
import org.koitharu.kotatsu.parsers.model.MangaListFilterOptions
import org.koitharu.kotatsu.parsers.model.MangaPage
import org.koitharu.kotatsu.parsers.model.ParserMangaSource
import org.koitharu.kotatsu.parsers.model.SortOrder
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.parsers.util.suspendlazy.suspendLazy

class ParserMangaRepository(
    private val parser: MangaParser,
    private val mirrorSwitcher: MirrorSwitcher,
    cache: MemoryContentCache,
) : CachingMangaRepository(cache),
    Interceptor {
    private val filterOptionsLazy =
        suspendLazy(Dispatchers.Default) {
            withMirrors {
                parser.getFilterOptions()
            }
        }

    override val source: ParserMangaSource
        get() = parser.source

    override val sortOrders: Set<SortOrder>
        get() = parser.availableSortOrders

    override val filterCapabilities: MangaListFilterCapabilities
        get() = parser.filterCapabilities

    override var defaultSortOrder: SortOrder
        get() = getConfig().defaultSortOrder ?: sortOrders.first()
        set(value) {
            getConfig().defaultSortOrder = value
        }

    var domain: String
        get() = parser.domain
        set(value) {
            getConfig()[parser.configKeyDomain] = value
        }

    val domains: Array<out String>
        get() = parser.configKeyDomain.presetValues

    override fun intercept(chain: Interceptor.Chain): Response = parser.intercept(chain)

    override suspend fun getList(
        offset: Int,
        order: SortOrder?,
        filter: MangaListFilter?,
    ): List<Manga> = withMirrors {
        traced("list offset=$offset") {
            parser.getList(offset, order ?: defaultSortOrder, filter ?: MangaListFilter.EMPTY)
        }
    }

    override suspend fun getPagesImpl(chapter: MangaChapter): List<MangaPage> = withMirrors {
        traced("pages chapter=${chapter.id}") { parser.getPages(chapter) }
    }

    override suspend fun getPageUrl(page: MangaPage): String {
        // A downloaded page reached through the online entry: a file or archive entry, not a path of the site
        if (page.url.isOfflinePageUrl()) return page.url
        return withMirrors {
            parser.getPageUrl(page).also { result ->
                check(result.isNotEmpty()) { "Page url is empty" }
            }
        }
    }

    override suspend fun getFilterOptions(): MangaListFilterOptions = filterOptionsLazy.get()

    suspend fun getFavicons(): Favicons = withMirrors {
        parser.getFavicons()
    }

    override suspend fun getRelatedMangaImpl(seed: Manga): List<Manga> = parser.getRelatedManga(seed)

    override suspend fun getDetailsImpl(manga: Manga): Manga = withMirrors {
        traced("details manga=${manga.id}") { parser.getDetails(manga) }
    }

    fun getAuthProvider(): MangaParserAuthProvider? = parser.authorizationProvider

    fun getRequestHeaders() = parser.getRequestHeaders()

    fun getConfigKeys(): List<ConfigKey<*>> = ArrayList<ConfigKey<*>>().also {
        parser.onCreateConfig(it)
    }

    fun isSlowdownEnabled(): Boolean = getConfig().isSlowdownEnabled

    fun getConfig() = parser.config as SourceSettings

    /** Logs source calls (tag `source`) with their duration while the logger runs; free otherwise. */
    private suspend inline fun <T> traced(op: String, block: () -> T): T {
        if (!AppLog.isLoggable(AppLog.WARN, "source")) return block()
        val name = source.name
        val start = System.nanoTime()
        try {
            return block().also { AppLog.d("source") { "$name $op ok ${(System.nanoTime() - start) / 1_000_000} ms" } }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLog.w("source", "$name $op failed after ${(System.nanoTime() - start) / 1_000_000} ms", e)
            throw e
        }
    }

    private suspend fun <T : Any> withMirrors(block: suspend () -> T): T {
        if (!mirrorSwitcher.isEnabled) {
            return block()
        }
        val initialResult = runCatchingCancellable { block() }
        if (initialResult.isValidResult()) {
            return initialResult.getOrThrow()
        }
        val newResult = mirrorSwitcher.trySwitchMirror(this, block)
        return newResult ?: initialResult.getOrThrow()
    }

    /**
     * A result that does not call for a mirror hunt. Any successful answer counts, an empty list included (last
     * page, no search match): hunting mirrors for it multiplied requests on every such answer. A failure that
     * the mirror cannot cure (challenge, login, proxy, rate limit) does not count either; the wrapped cause is
     * checked too, as parsers rethrow these inside their own exception.
     */
    private fun Result<Any>.isValidResult() = fold(
        onSuccess = { true },
        onFailure = { e ->
            e.isMirrorIndependent() || e.cause?.isMirrorIndependent() == true
        },
    )

    private fun Throwable.isMirrorIndependent() = this is CloudFlareProtectedException ||
        this is AuthRequiredException ||
        this is InteractiveActionRequiredException ||
        this is ProxyConfigException ||
        this is TooManyRequestExceptions
}
