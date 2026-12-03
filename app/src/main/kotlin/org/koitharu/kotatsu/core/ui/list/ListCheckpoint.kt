package org.koitharu.kotatsu.core.ui.list

import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.ui.BaseListAdapter
import org.koitharu.kotatsu.list.ui.model.EmptyState
import org.koitharu.kotatsu.list.ui.model.ErrorState
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.list.ui.model.LoadingState
import org.koitharu.kotatsu.list.ui.model.MangaListModel

/**
 * Remembers where the user was in a long list and offers a one-tap jump back to it.
 *
 * The spot is stored as the manga id of the topmost visible row plus its pixel offset, not as a scroll position:
 * History reorders itself, so an index alone would point at a different title by the time the user is back.
 *
 * The list is paginated, so after a cold start the remembered title is usually not loaded yet. The saved index
 * decides whether the jump is worth offering, and pages are pulled in only when the offer is accepted.
 */
class ListCheckpoint(
    private val scope: String,
    private val settings: AppSettings,
) {

    private var recyclerView: RecyclerView? = null
    private var onLoadMore: (() -> Unit)? = null
    private var snackbar: Snackbar? = null

    /** Set while waiting for the list to fill, so the decision is made on loaded content. */
    private var isArmed = false

    /** Non-null while paging towards the accepted checkpoint. */
    private var pendingTarget: Checkpoint? = null
    private var pageRequests = 0
    private var lastCount = -1

    private val scrollListener = object : RecyclerView.OnScrollListener() {

        override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
            if (dy != 0 && pendingTarget == null) {
                hide()
            }
        }

        override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
            if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                hide()
            }
        }
    }

    fun attach(recyclerView: RecyclerView, onLoadMore: () -> Unit) {
        this.recyclerView = recyclerView
        this.onLoadMore = onLoadMore
    }

    fun detach() {
        hide()
        isArmed = false
        recyclerView = null
        onLoadMore = null
    }

    /** Persists the topmost visible manga row and how far it was scrolled past. */
    fun save() {
        val rv = recyclerView ?: return
        val lm = rv.layoutManager as? LinearLayoutManager ?: return
        val firstPosition = lm.findFirstVisibleItemPosition()
        if (firstPosition == RecyclerView.NO_POSITION) {
            return
        }
        val items = (rv.adapter as? BaseListAdapter<*>)?.items ?: return
        // Only an error / empty / loading placeholder on screen: its position says nothing about the list
        if (items.none { it is MangaListModel }) {
            return
        }
        if (firstPosition < MIN_DISTANCE) {
            // Back near the top: an older, deeper position must not be offered again
            settings.clearListCheckpoint(scope)
            return
        }
        val lastPosition = lm.findLastVisibleItemPosition().coerceAtLeast(firstPosition)
        for (pos in firstPosition..lastPosition) {
            val candidate = items.getOrNull(pos) as? MangaListModel ?: continue
            val offset = (lm.findViewByPosition(pos)?.top ?: 0) - rv.paddingTop
            settings.setListCheckpoint(scope, Checkpoint(candidate.id, pos, offset).encode())
            return
        }
    }

    fun onResume() {
        isArmed = true
        pendingTarget = null
        lastCount = -1
        // Coming back to a list that is already loaded: no content change will announce it
        (recyclerView?.adapter as? BaseListAdapter<*>)?.items?.let(::tryShow)
    }

    fun onPause() {
        // A list that never got to show its content has nothing new to remember
        if (!isArmed) {
            save()
        }
        hide()
    }

    /** Call whenever the list content changes: the checkpoint can only be resolved once the list is loaded. */
    fun onContentChanged(items: List<ListModel>) {
        val target = pendingTarget
        if (target != null) {
            if (indexOf(items, target.mangaId) < 0 && items.size == lastCount) {
                // The list stopped growing and the title is not in it: it is gone
                pendingTarget = null
                hide()
            } else {
                scrollOrLoad(target, items)
            }
        } else {
            tryShow(items)
        }
    }

    fun hide() {
        snackbar?.dismiss()
        snackbar = null
        pendingTarget = null
        recyclerView?.removeOnScrollListener(scrollListener)
    }

    private fun tryShow(items: List<ListModel>) {
        val rv = recyclerView ?: return
        if (!isArmed || items.isEmpty() || items.any { it is LoadingState }) {
            return // not loaded yet, stay armed
        }
        isArmed = false
        if (items.any { it is EmptyState || it is ErrorState }) {
            return
        }
        // Already scrolled down (returning from a title, say): the user is where they were
        val current = (rv.layoutManager as? LinearLayoutManager)?.findFirstVisibleItemPosition() ?: 0
        if (current >= MIN_DISTANCE) {
            return
        }
        val checkpoint = Checkpoint.parse(settings.getListCheckpoint(scope)) ?: return
        if (!settings.isListCheckpointEnabled || checkpoint.index < MIN_DISTANCE) {
            return
        }
        // Already loaded and near the top: nowhere worth jumping to
        if (indexOf(items, checkpoint.mangaId) in 0 until MIN_DISTANCE) {
            return
        }
        snackbar = Snackbar.make(rv, R.string.list_checkpoint_jump, Snackbar.LENGTH_INDEFINITE)
            .setAction(R.string.list_checkpoint_go) { jump() }
            .also { it.show() }
        rv.removeOnScrollListener(scrollListener)
        rv.addOnScrollListener(scrollListener)
    }

    private fun jump() {
        val checkpoint = Checkpoint.parse(settings.getListCheckpoint(scope)) ?: return
        val items = (recyclerView?.adapter as? BaseListAdapter<*>)?.items ?: return
        pageRequests = 0
        scrollOrLoad(checkpoint, items)
    }

    /** Scrolls to the checkpoint, pulling in further pages first if it is not loaded yet. */
    private fun scrollOrLoad(checkpoint: Checkpoint, items: List<*>) {
        val rv = recyclerView ?: return
        val position = items.indexOfFirst { it is MangaListModel && it.id == checkpoint.mangaId }
        if (position >= 0) {
            pendingTarget = null
            (rv.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(position, checkpoint.offset)
            hide()
            return
        }
        if (pageRequests >= MAX_PAGE_REQUESTS) {
            hide()
            return
        }
        pendingTarget = checkpoint
        lastCount = items.size
        pageRequests++
        // Follow the list down as pages arrive, so the jump reads as travelling instead of a frozen screen
        if (items.isNotEmpty()) {
            (rv.layoutManager as? LinearLayoutManager)
                ?.scrollToPositionWithOffset(minOf(checkpoint.index, items.size - 1), 0)
        }
        onLoadMore?.invoke()
    }

    private fun indexOf(items: List<ListModel>, mangaId: Long) = items.indexOfFirst { it is MangaListModel && it.id == mangaId }

    private data class Checkpoint(
        val mangaId: Long,
        val index: Int,
        val offset: Int,
    ) {

        fun encode() = "$mangaId:$index:$offset"

        companion object {

            fun parse(raw: String?): Checkpoint? {
                val parts = raw?.split(':') ?: return null
                if (parts.size != 3) {
                    return null
                }
                val mangaId = parts[0].toLongOrNull() ?: return null
                val index = parts[1].toIntOrNull() ?: return null
                val offset = parts[2].toIntOrNull() ?: return null
                return if (mangaId == 0L) null else Checkpoint(mangaId, index, offset)
            }
        }
    }

    private companion object {

        /** Below this the checkpoint is close enough to the top that jumping would do nothing. */
        const val MIN_DISTANCE = 6

        /** Bounds how far the list will page itself to reach a checkpoint. */
        const val MAX_PAGE_REQUESTS = 48
    }
}
