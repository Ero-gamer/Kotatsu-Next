package org.koitharu.kotatsu.stats.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import coil3.ImageLoader
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.stats.ui.compose.LocalStatsCovers
import org.koitharu.kotatsu.stats.ui.compose.StatsCovers
import org.koitharu.kotatsu.stats.ui.compose.StatsScreenBento
import javax.inject.Inject

@AndroidEntryPoint
class StatsFragment : Fragment() {

    private val viewModel: StatsViewModel by viewModels()

    @Inject
    lateinit var imageLoader: ImageLoader

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val appContext = requireContext().applicationContext
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val state by viewModel.uiState.collectAsState()
                val covers = remember(imageLoader) { StatsCovers(appContext, imageLoader) }
                CompositionLocalProvider(LocalStatsCovers provides covers) {
                    StatsScreenBento(
                        state = state,
                        onRangeSelect = viewModel::selectRange,
                        onAllCategoriesClick = viewModel::clearCategories,
                        onCategoryToggle = { viewModel.toggleCategory(it.id) },
                        onSeriesClick = { item ->
                            viewLifecycleOwner.lifecycleScope.launch {
                                viewModel.findManga(item.mangaId)?.let { manga ->
                                    router.showStatisticSheet(manga)
                                }
                            }
                        },
                        onBackClick = null,
                        onClearClick = { showClearStatsDialog(requireContext(), viewModel::clearStats) },
                        applyStatusBarsPadding = false,
                    )
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel.onStatsCleared.observeEvent(viewLifecycleOwner) {
            Toast.makeText(requireContext(), R.string.stats_cleared, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }
}
