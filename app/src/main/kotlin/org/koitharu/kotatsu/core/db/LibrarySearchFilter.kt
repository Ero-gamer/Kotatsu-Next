package org.koitharu.kotatsu.core.db

import android.content.Context
import android.database.DatabaseUtils.sqlEscapeString
import org.koitharu.kotatsu.core.model.titleResId
import org.koitharu.kotatsu.core.parser.bundle.ActiveParsers
import org.koitharu.kotatsu.parsers.model.ContentType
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

    fun isKeyword(term: String): Boolean = state(term) != null || type(term) != null

    companion object {

        fun from(context: Context) = LibraryKeywords(
            states = MangaState.entries.associateBy { context.getString(it.titleResId).lowercase() },
            types = ContentType.entries.associateBy { context.getString(it.titleResId).lowercase() },
        )
    }
}

/** Words that must all match, and `-word`s that must not. */
internal class LibraryQuery(query: String, isLabel: (String) -> Boolean = { false }) {

    val phrase = query.trim()
    private val words = joinLabels(phrase.split(WHITESPACE).filter { it.isNotEmpty() }, isLabel)
    val excluded = words.filter { it.isExclusion() }.map { it.substring(1) }
    val included = words.filterNot { it.isExclusion() }

    /** The whole text as typed still matches, so titles containing spaces or dashes are never lost. */
    fun matches(term: (String) -> Boolean): Boolean = term(phrase) || (included.all(term) && excluded.none(term))

    fun toSql(term: (String) -> String): String {
        if (excluded.isEmpty() && included.size <= 1) {
            return term(phrase)
        }
        val all = included.map(term) + excluded.map { "NOT ${term(it)}" }
        return "(${term(phrase)} OR (${all.joinToString(" AND ")}))"
    }

    /** Keeps a status or type label of several words, such as "En curso", as one term. */
    private fun joinLabels(split: List<String>, isLabel: (String) -> Boolean): List<String> {
        val result = ArrayList<String>(split.size)
        var start = 0
        while (start < split.size) {
            var end = split.size
            while (end > start + 1 && !isLabel(split.subList(start, end).joinToString(" ").removePrefix("-"))) end--
            result += split.subList(start, end).joinToString(" ")
            start = end
        }
        return result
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
): String {
    // A source picked from the suggestions is that source, not its separate words
    val isSourceTitle = ActiveParsers.sources.any { it.title.equals(query.trim(), ignoreCase = true) }
    val parsed = LibraryQuery(query, keywords::isKeyword)
    val term = { term: String -> termCondition(term, keywords, categoryCondition) }
    return if (isSourceTitle) term(parsed.phrase) else parsed.toSql(term)
}

private fun termCondition(
    term: String,
    keywords: LibraryKeywords,
    categoryCondition: (pattern: String) -> String,
): String {
    // % and _ typed by the user are text, not wildcards
    val pattern = likePattern(term)
    // LIKE folds case for ASCII only, so other scripts are tried in their usual casings
    val titles = caseVariants(term).joinToString(" OR ") {
        val variant = likePattern(it)
        "manga.title LIKE $variant OR IFNULL(manga.alt_title, '') LIKE $variant"
    }
    val state = keywords.state(term)?.let { "OR IFNULL(manga.state, '') = ${sqlEscapeString(it.name)} " }.orEmpty()
    val type = keywords.type(term)?.let { "OR ${contentTypeCondition(it)} " }.orEmpty()
    // IFNULL keeps NOT(...) from dropping rows whose column is empty
    return "($titles " +
        "OR IFNULL(manga.author, '') LIKE $pattern ${sourceCondition(term)}$state$type" +
        "OR EXISTS(SELECT 1 FROM manga_tags mt JOIN tags t ON t.tag_id = mt.tag_id " +
        "WHERE mt.manga_id = manga.manga_id AND t.title LIKE $pattern) " +
        "OR ${categoryCondition(pattern)})"
}

private fun likePattern(term: String): String {
    // % and _ typed by the user are text, not wildcards
    val escaped = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    return sqlEscapeString("%$escaped%") + " ESCAPE '\\'"
}

/** [term] as typed and, when it leaves ASCII, in lower, upper and capitalized form. */
internal fun caseVariants(term: String): Set<String> {
    if (term.all { it.code < 128 }) return setOf(term)
    val lower = term.lowercase()
    val capitalized = lower.split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercaseChar() } }
    return linkedSetOf(term, lower, term.uppercase(), lower.replaceFirstChar { it.uppercaseChar() }, capitalized)
        // Turkish "kır" upper cases to "KIR", which LIKE would also match against "kir", a different word
        .filterTo(LinkedHashSet()) { variant -> 'ı' !in term || variant.any { it.code >= 128 } }
}
