package org.koitharu.kotatsu.scrobbling.common.domain

import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerManga
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure, deterministic matcher: scores a local manga's title and alternative titles against tracker
 * search candidates and decides whether one of them is safe to link without asking the user.
 */
object TrackerTitleMatcher {

    private val BRACKET_TAG_REGEX = Regex("\\s*[(\\[{【『「][^)\\]}】』」]{1,40}[)\\]}】』」]\\s*")

    /** A bracketed part that tells one work from another ("(Season 2)", "[Vol. 3]"), unlike an edition label. */
    private val QUALIFIER_REGEX = Regex(
        "[(\\[{【『「][^)\\]}】』」]{0,40}(?:\\d|season|volume|vol\\b|part|arc)[^)\\]}】』」]{0,40}[)\\]}】』」]",
        RegexOption.IGNORE_CASE,
    )
    private val APOSTROPHE_REGEX = Regex("['’`´]")
    private val AMPERSAND_REGEX = Regex("\\s*&\\s*")
    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{Nd}]+")
    private val SPACES_REGEX = Regex("\\s+")
    private val ALT_SPLIT_REGEX = Regex("[;|/\\n]+")
    private val LEADING_ARTICLE_REGEX = Regex("^(?:the|a|an)\\s+")
    private val TRAILING_EDITION_REGEX = Regex(
        "\\s*[-–:]\\s*(?:official|colored|full color|remastered|s\\d+|season\\s*\\d+)\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val JUNK_ALT_TITLES = setOf(
        "updating", "ongoing", "completed", "hiatus", "dropped", "cancelled", "canceled",
        "n/a", "na", "none", "tba", "tbd", "unknown", "null", "new",
    )

    private const val STRICT_EXACT_THRESHOLD = 0.98f
    private const val CORROBORATE_THRESHOLD = 0.95f
    private const val FUZZY_AUTO_THRESHOLD = 0.89f
    private const val FUZZY_RUNNER_UP_MAX = 0.80f
    private const val FUZZY_MIN_MARGIN = 0.10f
    private const val CLOSE_RUNNER_UP_THRESHOLD = 0.92f
    private const val MAX_QUERIES = 3
    private const val MAX_LEVENSHTEIN_LENGTH = 120
    private const val MAX_AMBIGUOUS_CANDIDATES = 8

    sealed interface MatchResult {

        /** High-confidence unique match: safe to link without interrupting the user. */
        data class Exact(val match: ScrobblerManga, val score: Float) : MatchResult

        /** Several close matches, or a similarity below auto-link confidence. */
        data object Ambiguous : MatchResult

        /** No candidate at all. */
        data object NoMatch : MatchResult
    }

    /** A tracker candidate with its title-similarity score (0f..1f). */
    data class ScoredCandidate(
        val manga: ScrobblerManga,
        val score: Float,
    )

    private data class Scored(
        val manga: ScrobblerManga,
        val score: Float,
        val isStrictExact: Boolean,
        val matchedLocalCount: Int,
    )

    /** Keeps bracketed edition tags: used to tell an exact title from an edition variant. */
    private fun normalizeStrict(raw: String): String {
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        val noApos = APOSTROPHE_REGEX.replace(nfkc, "")
        val amp = AMPERSAND_REGEX.replace(noApos, " and ")
        return NON_ALNUM_REGEX.replace(amp, " ").trim().lowercase(Locale.ROOT)
    }

    /** Strips bracketed edition tags like `[Official]` or `(Color)`. */
    fun normalize(raw: String): String {
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        val withoutTags = BRACKET_TAG_REGEX.replace(nfkc, " ")
        val withoutEdition = TRAILING_EDITION_REGEX.replace(withoutTags, "")
        val noApos = APOSTROPHE_REGEX.replace(withoutEdition, "")
        val amp = AMPERSAND_REGEX.replace(noApos, " and ")
        val stripped = NON_ALNUM_REGEX.replace(amp, " ").trim().lowercase(Locale.ROOT)
        return stripped.ifEmpty { normalizeStrict(raw) }
    }

    private fun cleanSearchQuery(raw: String): String {
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        val withoutTags = BRACKET_TAG_REGEX.replace(nfkc, " ").trim()
        val withoutEdition = TRAILING_EDITION_REGEX.replace(withoutTags, "").trim()
        val beforeSubtitle = withoutEdition
            .substringBefore(" - ")
            .substringBefore(" – ")
            .substringBefore(": ")
            .substringBefore("：")
            .substringBefore(";")
            .trim()
        val chosen = if (beforeSubtitle.length >= 3) beforeSubtitle else withoutEdition
        return SPACES_REGEX.replace(chosen, " ").trim()
    }

    /** Splits packed alt-title strings (`"A ; B / C"`) into clean individual titles. */
    private fun unpackTitles(title: String, altTitles: Collection<String>): List<String> {
        val out = LinkedHashSet<String>()
        fun accept(raw: String) {
            val p = raw.trim().trimEnd(',', ';', '/', '|', '-')
            if (p.length >= 2 && p.lowercase(Locale.ROOT) !in JUNK_ALT_TITLES) out.add(p)
        }
        // the primary title is one title even when it holds a separator ("Fate/Zero"); only alternatives are split
        title.trim().takeIf { it.isNotEmpty() }?.let(::accept)
        for (raw in altTitles) {
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) ALT_SPLIT_REGEX.split(trimmed).forEach(::accept)
        }
        return out.toList()
    }

    /** Up to [MAX_QUERIES] distinct search queries: the title, its cleaned form, then one alternative title. */
    fun buildSearchQueries(title: String, altTitles: Collection<String>): List<String> {
        val seen = HashSet<String>()
        val out = ArrayList<String>(MAX_QUERIES)
        fun tryAdd(q: String) {
            val trimmed = q.trim()
            if (trimmed.length >= 2 && out.size < MAX_QUERIES && seen.add(normalizeStrict(trimmed))) {
                out.add(trimmed)
            }
        }
        tryAdd(title)
        cleanSearchQuery(title).takeIf { it.length >= 3 }?.let(::tryAdd)
        unpackTitles("", altTitles)
            .firstOrNull { it.length in 3..80 && normalizeStrict(it) !in seen }
            ?.let(::tryAdd)
        return out
    }

    private fun scoreTitlePair(aRaw: String, bRaw: String): Float {
        val strictA = normalizeStrict(aRaw)
        val strictB = normalizeStrict(bRaw)
        if (strictA.isEmpty() || strictB.isEmpty()) return 0f
        if (strictA == strictB) return 1.0f
        if (strictA.replace(" ", "") == strictB.replace(" ", "")) return 0.99f
        val a = normalize(aRaw)
        val b = normalize(bRaw)
        if (a.isEmpty() || b.isEmpty()) return 0f
        val aHadBrackets = strictA != a
        val bHadBrackets = strictB != b
        // "Series (Season 2)" is not "Series": a bracket that names a season, volume or number is part of the title
        val hasQualifier = QUALIFIER_REGEX.containsMatchIn(Normalizer.normalize(aRaw, Normalizer.Form.NFKC)) ||
            QUALIFIER_REGEX.containsMatchIn(Normalizer.normalize(bRaw, Normalizer.Form.NFKC))
        val aCompact = a.replace(" ", "")
        val bCompact = b.replace(" ", "")
        // Only the candidate carries an edition tag like "(Colored)": a clean candidate must beat it.
        if (aCompact == bCompact) {
            return if (hasQualifier || (bHadBrackets && !aHadBrackets)) 0.93f else 0.98f
        }
        val aNoArt = LEADING_ARTICLE_REGEX.replace(a, "")
        val bNoArt = LEADING_ARTICLE_REGEX.replace(b, "")
        if (aNoArt.length >= 4 && aNoArt == bNoArt) {
            return if (hasQualifier || (bHadBrackets && !aHadBrackets)) 0.91f else 0.97f
        }
        return fuzzyScore(aCompact, bCompact, a, b)
    }

    /** Blend of edit distance and shared words, plus guarded boosts for typos and added subtitles. */
    private fun fuzzyScore(aCompact: String, bCompact: String, a: String, b: String): Float {
        val tokensA = a.split(' ').filter { it.isNotEmpty() }.toSet()
        val tokensB = b.split(' ').filter { it.isNotEmpty() }.toSet()
        val union = tokensA.union(tokensB).size
        val jaccard = if (union == 0) 0f else tokensA.intersect(tokensB).size.toFloat() / union
        val maxLen = max(aCompact.length, bCompact.length)
        val dist = levenshtein(aCompact, bCompact)
        val levSim = if (maxLen == 0) 0f else 1f - dist.toFloat() / maxLen
        val digitsEqual = aCompact.filter { it.isDigit() } == bCompact.filter { it.isDigit() }
        // differing digits ("Title 1" vs "Title 2") are different volumes or seasons: never auto-link on a blend
        val blendCap = if (digitsEqual) 0.95f else FUZZY_AUTO_THRESHOLD - 0.01f
        val blended = (0.58f * levSim + 0.42f * jaccard).coerceAtMost(blendCap)
        return max(max(blended, typoBoost(aCompact, bCompact, dist, levSim)), containsBoost(aCompact, bCompact))
            .coerceIn(0f, 0.95f)
    }

    /** 1-2 character typo or possessive on longer titles; off when the digits differ ("Title" vs "Title 2"). */
    private fun typoBoost(aCompact: String, bCompact: String, dist: Int, levSim: Float): Float {
        val minLen = min(aCompact.length, bCompact.length)
        val digitsEqual = aCompact.filter { it.isDigit() } == bCompact.filter { it.isDigit() }
        val isTypo = digitsEqual &&
            ((minLen >= 10 && dist <= 2) || (minLen >= 7 && dist == 1)) &&
            abs(aCompact.length - bCompact.length) <= 2
        return if (isTypo) (levSim * 0.98f).coerceAtMost(0.95f) else 0f
    }

    /** Capped below the auto-link threshold so a spin-off never auto-links to its base series. */
    private fun containsBoost(aCompact: String, bCompact: String): Float {
        val minLen = min(aCompact.length, bCompact.length)
        val maxLen = max(aCompact.length, bCompact.length)
        val contains = minLen >= 4 && (aCompact.contains(bCompact) || bCompact.contains(aCompact))
        return if (contains) (0.70f * (minLen.toFloat() / maxLen) + 0.16f).coerceAtMost(0.87f) else 0f
    }

    private fun evaluate(localTitles: List<String>, candidate: ScrobblerManga): Scored {
        val candidateTitles = buildList {
            if (candidate.name.isNotBlank()) add(candidate.name)
            candidate.altName?.takeIf { it.isNotBlank() }?.let { alt ->
                add(alt)
                ALT_SPLIT_REGEX.split(alt).map { it.trim() }.filterTo(this) { it.length >= 2 }
            }
            candidate.extraTitles.filterTo(this) { it.isNotBlank() }
        }
        var best = 0f
        var strictExact = false
        val corroborated = HashSet<String>()
        for (local in localTitles) {
            if (local.isBlank()) continue
            val strictLocal = normalizeStrict(local)
            var bestForLocal = 0f
            for (cand in candidateTitles) {
                val s = scoreTitlePair(local, cand)
                if (s > bestForLocal) bestForLocal = s
                if (strictLocal.isNotEmpty() && strictLocal == normalizeStrict(cand)) strictExact = true
            }
            best = max(best, bestForLocal)
            if (bestForLocal >= CORROBORATE_THRESHOLD && strictLocal.isNotEmpty()) corroborated.add(strictLocal)
        }
        if (candidate.isBestMatch && best >= 0.85f && best < 1.0f) {
            best = (best + 0.01f).coerceAtMost(0.99f)
        }
        return Scored(candidate, best, strictExact, corroborated.size)
    }

    fun match(title: String, altTitles: Collection<String>, candidates: List<ScrobblerManga>): MatchResult {
        if (candidates.isEmpty()) return MatchResult.NoMatch
        val localTitles = unpackTitles(title, altTitles)
        if (localTitles.isEmpty()) return MatchResult.NoMatch
        val scored = candidates
            .distinctBy { it.id }
            .map { evaluate(localTitles, it) }
            .sortedWith(
                compareByDescending<Scored> { it.score }
                    .thenByDescending { it.matchedLocalCount }
                    .thenByDescending { it.isStrictExact }
                    .thenByDescending { it.manga.popularity },
            )
        val top = scored.first()
        val runnerUp = scored.getOrNull(1)
        val runnerUpScore = runnerUp?.score ?: 0f
        val dominatesCorroboration = runnerUp != null &&
            top.matchedLocalCount >= 2 &&
            top.matchedLocalCount > runnerUp.matchedLocalCount
        val dominatesPopularity = runnerUp != null &&
            top.manga.popularity >= 10 &&
            top.manga.popularity >= runnerUp.manga.popularity.coerceAtLeast(1) * 5
        // An exact title wins over edition variants, stub duplicates, or a runner-up backed by fewer local titles.
        val strictBeatsRunnerUp = top.score >= STRICT_EXACT_THRESHOLD && (
            runnerUpScore < CLOSE_RUNNER_UP_THRESHOLD ||
                (top.isStrictExact && runnerUp?.isStrictExact == false) ||
                dominatesCorroboration ||
                dominatesPopularity
            )
        // A unique high-confidence fuzzy match: a 1-2 character typo, a missing article, minor phrasing.
        val clearFuzzyWinner = top.score >= FUZZY_AUTO_THRESHOLD &&
            runnerUpScore < FUZZY_RUNNER_UP_MAX &&
            top.score - runnerUpScore >= FUZZY_MIN_MARGIN
        return if (strictBeatsRunnerUp || clearFuzzyWinner) {
            MatchResult.Exact(top.manga, top.score)
        } else {
            MatchResult.Ambiguous
        }
    }

    /** Similarity (0f..1f) of a candidate with the given [localTitles]. */
    fun scoreCandidate(localTitles: Collection<String>, candidateName: String, candidateAltName: String?): Float {
        val candidate = ScrobblerManga(
            id = 0L,
            name = candidateName,
            altName = candidateAltName,
            cover = "",
            url = "",
            isBestMatch = false,
        )
        return evaluate(localTitles.toList(), candidate).score
    }

    /** Best [limit] candidates for a manual pick, most similar first. */
    fun rankCandidates(
        title: String,
        altTitles: Collection<String>,
        candidates: List<ScrobblerManga>,
        limit: Int = MAX_AMBIGUOUS_CANDIDATES,
    ): List<ScoredCandidate> {
        val distinct = candidates.distinctBy { it.id }
        val localTitles = unpackTitles(title, altTitles)
        if (localTitles.isEmpty()) return distinct.take(limit).map { ScoredCandidate(it, 0f) }
        return distinct
            .map { evaluate(localTitles, it) }
            .sortedWith(
                compareByDescending<Scored> { it.score }
                    .thenByDescending { it.matchedLocalCount }
                    .thenByDescending { it.manga.popularity },
            )
            .take(limit)
            .map { ScoredCandidate(it.manga, it.score) }
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        // too long to compare cheaply; never report a prefix match as a near-identical title
        if (a.length > MAX_LEVENSHTEIN_LENGTH || b.length > MAX_LEVENSHTEIN_LENGTH) return max(a.length, b.length)
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }
}
