package org.koitharu.kotatsu.reader.domain

/**
 * How hard the reader works ahead of the user: what is fetched, loaded and kept alive around the current page.
 *
 * @property pagesAhead pages fetched ahead of the current one; 0 = adapt to reading speed and connection
 * @property pagesBehind pages fetched behind the current one
 * @property loads page loads running at once for what is on screen
 * @property loadsAhead of those, how many background loads may run at once
 * @property offscreenPages pages kept ready on each side in the paged reader
 * @property webtoonCache off-screen webtoon pages kept bound
 * @property webtoonPool recycled webtoon views kept
 * @property nextChapterPages the next chapter is loaded once the reader is this many pages from the end of what is loaded
 */
data class ReaderTuning(
    val pagesAhead: Int,
    val pagesBehind: Int,
    val loads: Int,
    val loadsAhead: Int,
    val offscreenPages: Int,
    val webtoonCache: Int,
    val webtoonPool: Int,
    val nextChapterPages: Int = 2,
) {

    companion object {

        /** The original, conservative reader: a fixed window ahead, nothing behind, few loads at once. */
        val DEFAULT = ReaderTuning(
            pagesAhead = 6,
            pagesBehind = 0,
            loads = 3,
            loadsAhead = 2,
            offscreenPages = 2,
            webtoonCache = 2,
            webtoonPool = 5,
            nextChapterPages = 2,
        )

        /** Adaptive window both ways and more loads at once: faster on a good device and connection. */
        val PERFORMANCE = ReaderTuning(
            pagesAhead = 0,
            pagesBehind = 2,
            loads = 5,
            loadsAhead = 3,
            offscreenPages = 2,
            webtoonCache = 2,
            webtoonPool = 5,
            nextChapterPages = 5,
        )

        /** The preset a device is best served by: a small-RAM one keeps the conservative reader. */
        fun suggestedPreset(isMemoryConstrained: Boolean): ReaderPreset =
            if (isMemoryConstrained) ReaderPreset.DEFAULT else ReaderPreset.PERFORMANCE
    }
}

enum class ReaderPreset(val tuning: ReaderTuning?) {
    DEFAULT(ReaderTuning.DEFAULT),
    PERFORMANCE(ReaderTuning.PERFORMANCE),

    /** Every value is taken from the sliders. */
    CUSTOM(null),
}
