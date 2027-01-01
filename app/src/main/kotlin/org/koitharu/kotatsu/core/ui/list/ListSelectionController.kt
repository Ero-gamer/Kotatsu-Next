package org.koitharu.kotatsu.core.ui.list

import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.view.ActionMode
import androidx.appcompat.widget.PopupMenu
import androidx.collection.LongSet
import androidx.collection.longSetOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.recyclerview.widget.RecyclerView
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryOwner
import kotlinx.coroutines.Dispatchers
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.list.decor.AbstractSelectionItemDecoration
import org.koitharu.kotatsu.core.util.ext.toLongArray
import org.koitharu.kotatsu.core.util.ext.toSet
import kotlin.coroutines.EmptyCoroutineContext

private const val KEY_SELECTION = "selection"
private const val KEY_ANCHOR = "anchor"
private const val PROVIDER_NAME = "selection_decoration"

class ListSelectionController(
    private val appCompatDelegate: AppCompatDelegate,
    private val decoration: AbstractSelectionItemDecoration,
    private val registryOwner: SavedStateRegistryOwner,
    private val callback: Callback,
) : ActionMode.Callback,
    SavedStateRegistry.SavedStateProvider {

    private var actionMode: ActionMode? = null
    private var focusedItemId: LongSet? = null

    var useActionMode: Boolean = true

    /**
     * All selectable ids in display order. When set, the controller offers "select all" and "select range"
     * and a long press on an item while selecting picks everything between it and the last picked item.
     */
    var orderedIdsProvider: (() -> List<Long>)? = null

    private var anchorId: Long? = null

    val count: Int
        get() = if (focusedItemId != null) 1 else decoration.checkedItemsCount

    init {
        registryOwner.lifecycle.addObserver(StateEventObserver())
    }

    fun snapshot(): Set<Long> = (focusedItemId ?: peekCheckedIds()).toSet()

    fun peekCheckedIds(): LongSet = focusedItemId ?: decoration.checkedItemsIds

    fun clear() {
        decoration.clearSelection()
        notifySelectionChanged()
    }

    /** Drops selected ids that are no longer in the list, finishing the selection if none remain. */
    fun retainAll(validIds: Set<Long>) {
        if (decoration.checkedItemsCount == 0) return
        val stale = decoration.checkedItemsIds.toSet().filterNot { it in validIds }
        if (stale.isEmpty()) return
        stale.forEach { decoration.setItemIsChecked(it, false) }
        // A range must not start from an item that is gone
        anchorId?.let { if (it !in validIds) anchorId = null }
        // A context popup on one item owns the screen: prune the checked ids now, report once it closes
        if (focusedItemId == null) notifySelectionChanged()
    }

    /** Selects every visible entry. */
    fun selectAll(): Boolean {
        val ids = orderedIdsProvider?.invoke().orEmpty()
        if (ids.isEmpty()) return false
        addAll(ids)
        return true
    }

    /** Selects all entries between the first and the last selected one. */
    fun selectRange(): Boolean {
        val ids = orderedIdsProvider?.invoke() ?: return false
        val checked = decoration.checkedItemsIds
        val first = ids.indexOfFirst { it in checked }
        val last = ids.indexOfLast { it in checked }
        if (first < 0 || last <= first) return false
        decoration.checkAll(ids.subList(first, last + 1))
        notifySelectionChanged()
        return true
    }

    private fun hasGap(ids: List<Long>): Boolean {
        val checked = decoration.checkedItemsIds
        val first = ids.indexOfFirst { it in checked }
        val last = ids.indexOfLast { it in checked }
        if (first < 0 || last <= first) return false
        for (i in first..last) {
            if (ids[i] !in checked) return true
        }
        return false
    }

    private fun selectBetween(from: Long, to: Long): Boolean {
        val ids = orderedIdsProvider?.invoke() ?: return false
        val a = ids.indexOf(from)
        val b = ids.indexOf(to)
        if (a < 0 || b < 0) return false
        decoration.checkAll(ids.subList(minOf(a, b), maxOf(a, b) + 1))
        anchorId = to
        notifySelectionChanged()
        return true
    }

    fun addAll(ids: Collection<Long>) {
        if (ids.isEmpty()) {
            return
        }
        startActionMode()
        decoration.checkAll(ids)
        notifySelectionChanged()
    }

    fun attachToRecyclerView(recyclerView: RecyclerView) {
        recyclerView.addItemDecoration(decoration)
    }

    override fun saveState(): Bundle {
        val bundle = Bundle(2)
        // Not the temporary context-popup focus: after recreation it would start a selection with no popup
        bundle.putLongArray(KEY_SELECTION, decoration.checkedItemsIds.toLongArray())
        anchorId?.let { bundle.putLong(KEY_ANCHOR, it) }
        return bundle
    }

    fun onItemClick(id: Long): Boolean {
        if (decoration.checkedItemsCount != 0) {
            decoration.toggleItemChecked(id)
            if (id in decoration.checkedItemsIds) {
                anchorId = id
            } else if (anchorId == id) {
                anchorId = null
            }
            if (decoration.checkedItemsCount == 0) {
                actionMode?.finish()
            } else {
                actionMode?.invalidate()
            }
            notifySelectionChanged()
            return true
        }
        return false
    }

    fun onItemLongClick(view: View, id: Long): Boolean = if (useActionMode) {
        val anchor = anchorId
        if (anchor != null && decoration.checkedItemsCount != 0 && anchor != id && selectBetween(anchor, id)) {
            true
        } else {
            startSelection(id)
        }
    } else {
        onItemContextClick(view, id)
    }

    fun onItemContextClick(view: View, id: Long): Boolean {
        focusedItemId = longSetOf(id)
        val menu = PopupMenu(view.context, view)
        callback.onCreateActionMode(this, menu.menuInflater, menu.menu)
        callback.onPrepareActionMode(this, null, menu.menu)
        if (orderedIdsProvider != null) {
            // Selecting many titles needs the action mode, not the popup of a single title
            menu.menu.findItem(R.id.action_select_all)?.isVisible = false
            menu.menu.findItem(R.id.action_select_range)?.isVisible = false
        }
        menu.setForceShowIcon(true)
        if (menu.menu.hasVisibleItems()) {
            menu.setOnMenuItemClickListener { menuItem ->
                callback.onActionItemClicked(this, null, menuItem)
            }
            menu.setOnDismissListener {
                focusedItemId = null
            }
            menu.show()
            return true
        } else {
            focusedItemId = null
            return false
        }
    }

    fun startSelection(id: Long): Boolean = startActionMode()?.also {
        anchorId = id
        decoration.setItemIsChecked(id, true)
        notifySelectionChanged()
    } != null

    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean = callback.onCreateActionMode(this, mode.menuInflater, menu)

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
        val result = callback.onPrepareActionMode(this, mode, menu)
        val ids = orderedIdsProvider?.invoke()
        // Without a provider the callback owns these actions (chapters)
        if (ids != null) {
            // Checked ids that are not on screen (restored, still loading) must not hide "select all"
            val checked = decoration.checkedItemsIds
            menu.findItem(R.id.action_select_all)?.isVisible = ids.any { it !in checked }
            menu.findItem(R.id.action_select_range)?.isVisible = hasGap(ids)
        }
        return result
    }

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean = when {
        orderedIdsProvider != null && item.itemId == R.id.action_select_all -> selectAll()
        orderedIdsProvider != null && item.itemId == R.id.action_select_range -> selectRange()
        else -> callback.onActionItemClicked(this, mode, item)
    }

    override fun onDestroyActionMode(mode: ActionMode) {
        callback.onDestroyActionMode(this, mode)
        clear()
        anchorId = null
        actionMode = null
    }

    private fun startActionMode(): ActionMode? {
        focusedItemId = null
        return actionMode ?: appCompatDelegate.startSupportActionMode(this).also {
            actionMode = it
        }
    }

    private fun notifySelectionChanged() {
        val count = decoration.checkedItemsCount
        callback.onSelectionChanged(this, count)
        if (count == 0) {
            actionMode?.finish()
        } else {
            actionMode?.invalidate()
        }
    }

    /** Call when the list behind [orderedIdsProvider] changed: "select all" / "select range" depend on it. */
    fun onOrderedIdsChanged() {
        if (orderedIdsProvider != null) actionMode?.invalidate()
    }

    private fun restoreState(ids: Collection<Long>, anchor: Long?) {
        if (ids.isEmpty() || decoration.checkedItemsCount != 0) {
            return
        }
        decoration.checkAll(ids)
        anchorId = anchor?.takeIf { it in ids }
        startActionMode()
        notifySelectionChanged()
    }

    interface Callback {

        fun onSelectionChanged(controller: ListSelectionController, count: Int)

        fun onCreateActionMode(controller: ListSelectionController, menuInflater: MenuInflater, menu: Menu): Boolean

        fun onPrepareActionMode(controller: ListSelectionController, mode: ActionMode?, menu: Menu): Boolean {
            mode?.title = controller.count.toString()
            return true
        }

        fun onActionItemClicked(controller: ListSelectionController, mode: ActionMode?, item: MenuItem): Boolean

        fun onDestroyActionMode(controller: ListSelectionController, mode: ActionMode) = Unit
    }

    private inner class StateEventObserver : LifecycleEventObserver {

        override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
            if (event == Lifecycle.Event.ON_CREATE) {
                source.lifecycle.removeObserver(this)
                val registry = registryOwner.savedStateRegistry
                registry.unregisterSavedStateProvider(PROVIDER_NAME)
                registry.registerSavedStateProvider(PROVIDER_NAME, this@ListSelectionController)
                val state = registry.consumeRestoredStateForKey(PROVIDER_NAME)
                if (state != null) {
                    Dispatchers.Main.dispatch(EmptyCoroutineContext) {
                        // == Handler.post
                        if (source.lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) {
                            restoreState(
                                state.getLongArray(KEY_SELECTION)?.toList().orEmpty(),
                                if (state.containsKey(KEY_ANCHOR)) state.getLong(KEY_ANCHOR) else null,
                            )
                        }
                    }
                }
            }
        }
    }
}
