package org.koitharu.kotatsu.reader.domain

/**
 * Median height/width ratio of the last [capacity] pages that were shown. A webtoon page that has not arrived yet
 * is given the height such a page usually has, so the strip does not jump when the real image replaces a thin
 * placeholder. The median (not the mean) so one odd page - a cover, a double spread - does not skew it.
 */
class PageRatioTracker(private val capacity: Int = CAPACITY) {

    private val ratios = ArrayDeque<Float>()

    // The exact ratio of every page seen lately: a page that comes back (re-bound after its view was recycled) gets
    // the height it really has, so its image replacing the placeholder moves nothing.
    private val pages = object : LinkedHashMap<Long, Float>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Float>?) = size > PAGE_CAPACITY
    }

    @Synchronized
    fun record(width: Int, height: Int, pageId: Long? = null) {
        if (width <= 0 || height <= 0) return
        val ratio = height.toFloat() / width
        if (pageId != null) {
            pages[pageId] = ratio
        }
        ratios.addLast(ratio)
        while (ratios.size > capacity) ratios.removeFirst()
    }

    @Synchronized
    private fun pageRatio(pageId: Long): Float? = pages[pageId]

    /** Median ratio, or null while nothing has been recorded. */
    @Synchronized
    fun median(): Float? {
        if (ratios.isEmpty()) return null
        val sorted = ratios.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2f
    }

    /**
     * Height in px of a placeholder [widthPx] wide, or 0 when no ratio is known (no placeholder). A page seen before
     * has its own exact height, never taller than [maxPx] (a page is shown at most as tall as the list).
     */
    fun placeholderHeight(widthPx: Int, pageId: Long? = null, maxPx: Int = Int.MAX_VALUE): Int {
        if (widthPx <= 0) return 0
        val own = pageId?.let { pageRatio(it) }
        if (own != null) return (widthPx * own).toInt().coerceAtMost(maxPx.coerceAtLeast(1))
        val ratio = median() ?: return 0
        return (widthPx * ratio.coerceIn(MIN_RATIO, MAX_RATIO)).toInt().coerceAtMost(maxPx.coerceAtLeast(1))
    }

    @Synchronized
    fun clear() {
        ratios.clear()
        pages.clear()
    }

    companion object {
        const val CAPACITY = 16
        const val PAGE_CAPACITY = 1024
        const val MIN_RATIO = 0.3f
        const val MAX_RATIO = 6f
    }
}
