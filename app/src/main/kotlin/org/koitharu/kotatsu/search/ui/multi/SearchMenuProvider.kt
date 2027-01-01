package org.koitharu.kotatsu.search.ui.multi

import android.os.Build
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.core.view.MenuProvider
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.MangaState
import org.koitharu.kotatsu.search.domain.SearchKind

private val STATE_ITEMS = listOf(
    R.id.action_state_ongoing to MangaState.ONGOING,
    R.id.action_state_finished to MangaState.FINISHED,
    R.id.action_state_paused to MangaState.PAUSED,
    R.id.action_state_abandoned to MangaState.ABANDONED,
    R.id.action_state_upcoming to MangaState.UPCOMING,
)

private val TYPE_ITEMS = listOf(
    R.id.action_type_manga to ContentType.MANGA,
    R.id.action_type_manhwa to ContentType.MANHWA,
    R.id.action_type_manhua to ContentType.MANHUA,
    R.id.action_type_comics to ContentType.COMICS,
)

class SearchMenuProvider(
    private val activity: SearchActivity,
    private val viewModel: SearchViewModel,
) : MenuProvider {

    override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
        menuInflater.inflate(R.menu.opt_search_kind, menu)
    }

    override fun onPrepareMenu(menu: Menu) {
        super.onPrepareMenu(menu)
        menu.findItem(
            when (viewModel.kind) {
                SearchKind.SIMPLE -> R.id.action_kind_simple
                SearchKind.TITLE -> R.id.action_kind_title
                SearchKind.AUTHOR -> R.id.action_kind_author
                SearchKind.TAG -> R.id.action_kind_tag
            },
        )?.isChecked = true
        menu.findItem(R.id.action_filter_pinned_only)?.isVisible = !viewModel.isCustomSimilar
        menu.findItem(R.id.action_filter_hide_empty)?.isChecked = viewModel.isHideEmpty
        val selected = viewModel.selectedStates.value
        for ((id, state) in STATE_ITEMS) {
            menu.findItem(id)?.isChecked = state in selected
        }
        val selectedTypes = viewModel.selectedTypes.value
        for ((id, type) in TYPE_ITEMS) {
            menu.findItem(id)?.isChecked = type in selectedTypes
        }
    }

    override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
        STATE_ITEMS.firstOrNull { it.first == menuItem.itemId }?.let { (_, state) ->
            viewModel.toggleState(state)
            menuItem.isChecked = state in viewModel.selectedStates.value
            return true
        }
        TYPE_ITEMS.firstOrNull { it.first == menuItem.itemId }?.let { (_, type) ->
            viewModel.toggleType(type)
            menuItem.isChecked = type in viewModel.selectedTypes.value
            return true
        }
        when (menuItem.itemId) {
            R.id.action_filter_pinned_only -> {
                menuItem.isChecked = !menuItem.isChecked
                viewModel.setPinnedOnly(menuItem.isChecked)
                return true
            }

            R.id.action_filter_hide_empty -> {
                menuItem.isChecked = !menuItem.isChecked
                viewModel.setHideEmpty(menuItem.isChecked)
                return true
            }
        }

        val newKind = when (menuItem.itemId) {
            R.id.action_kind_simple -> SearchKind.SIMPLE
            R.id.action_kind_title -> SearchKind.TITLE
            R.id.action_kind_author -> SearchKind.AUTHOR
            R.id.action_kind_tag -> SearchKind.TAG
            else -> return false
        }
        if (newKind != viewModel.kind) {
            activity.router.openSearch(
                query = viewModel.query,
                kind = newKind,
                similar = viewModel.isSimilar,
                states = viewModel.selectedStates.value,
                types = viewModel.selectedTypes.value,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out, 0)
            } else {
                activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            }
            activity.finishAfterTransition()
        }
        return true
    }
}
