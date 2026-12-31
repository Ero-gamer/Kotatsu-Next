package org.koitharu.kotatsu.core.db

import android.content.Context
import android.database.DatabaseUtils.sqlEscapeString
import org.koitharu.kotatsu.core.model.titleResId
import org.koitharu.kotatsu.core.parser.bundle.ActiveParsers
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaState

/** Status and type words a library search understands: the English names and the labels on screen. */
class LibraryKeywords(
    private val states: Map<String, MangaState> = emptyMap(),
    private val types: Map<String, ContentType> = emptyMap(),
) {

    fun state(term: String): MangaState? = states[term.lowercase()]
        ?: MangaState.entries.find { it.name.equals(term, ignoreCase = true) }
        ?: MangaState.FINISHED.takeIf { term.equals("completed", ignoreCase = true) }

    fun type(term: String): ContentType? = types[term.lowercase()]
        ?: ContentType.entries.find { it.name.equals(term, ignoreCase = true) }

    companion object {

        fun from(context: Context) = LibraryKeywords(
            states = MangaState.entries.associateBy { context.getString(it.titleResId).lowercase() },
            types = ContentType.entries.associateBy { context.getString(it.titleResId).lowercase() },
        )
    }
}

/** Words that must all match, and `-word`s that must not. */
internal class LibraryQuery(query: String) {

    val phrase = query.trim()
    private val words = phrase.split(WHITESPACE).filter { it.isNotEmpty() }
    val excluded = words.filter { it.isExclusion() }.map { it.substring(1) }
    val included = words.filterNot { it.isExclusion() }

    /** The whole text as typed still matches, so titles containing spaces or dashes are never lost. */
    fun matches(term: (String) -> Boolean): Boolean =
        term(phrase) || (included.all(term) && excluded.none(term))

    fun toSql(term: (String) -> String): String {
        if (excluded.isEmpty() && included.size <= 1) {
            return term(phrase)
        }
        val all = included.map(term) + excluded.map { "NOT ${term(it)}" }
        return "(${term(phrase)} OR (${all.joinToString(" AND ")}))"
    }

    private fun String.isExclusion() = length > 1 && startsWith('-')

    private companion object {

        val WHITESPACE = Regex("\\s+")
    }
}

/**
 * SQL predicate for the History and Favourites search box over a joined `manga` row.
 * [categoryCondition] matches the favourite list name, which differs per table.
 */
internal fun librarySearchCondition(
    query: String,
    keywords: LibraryKeywords,
    categoryCondition: (pattern: String) -> String,
): String = LibraryQuery(query).toSql { term ->
    val pattern = sqlEscapeString("%$term%")
    val state = keywords.state(term)?.let { "OR IFNULL(manga.state, '') = ${sqlEscapeString(it.name)} " }.orEmpty()
    val type = keywords.type(term)?.let { "OR ${contentTypeCondition(it)} " }.orEmpty()
    // IFNULL keeps NOT(...) from dropping rows whose column is empty
    "(manga.title LIKE $pattern OR IFNULL(manga.alt_title, '') LIKE $pattern " +
        "OR IFNULL(manga.author, '') LIKE $pattern ${sourceCondition(term)}$state$type" +
        "OR EXISTS(SELECT 1 FROM manga_tags mt JOIN tags t ON t.tag_id = mt.tag_id " +
        "WHERE mt.manga_id = manga.manga_id AND t.title LIKE $pattern) " +
        "OR ${categoryCondition(pattern)})"
}

/** In-memory twin of [librarySearchCondition] for the on-device list, which is not read from SQL. */
internal fun Manga.matchesLibraryQuery(query: String, keywords: LibraryKeywords): Boolean {
    val contentType = ActiveParsers.sources.find { it.name == source.name }?.contentType
    return LibraryQuery(query).matches { term ->
        title.contains(term, ignoreCase = true) ||
            altTitles.any { it.contains(term, ignoreCase = true) } ||
            authors.any { it.contains(term, ignoreCase = true) } ||
            tags.any { it.title.contains(term, ignoreCase = true) } ||
            source.name in sourceNamesFor(term) ||
            (state != null && state == keywords.state(term)) ||
            (contentType != null && contentType == keywords.type(term))
    }
}
