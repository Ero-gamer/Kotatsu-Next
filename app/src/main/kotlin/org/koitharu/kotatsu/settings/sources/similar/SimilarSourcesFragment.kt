package org.koitharu.kotatsu.settings.sources.similar

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.model.isNsfw
import org.koitharu.kotatsu.core.model.unwrap
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.ui.BaseFragment
import org.koitharu.kotatsu.core.ui.util.RecyclerViewOwner
import org.koitharu.kotatsu.core.util.ext.consumeAllSystemBarsInsets
import org.koitharu.kotatsu.core.util.ext.container
import org.koitharu.kotatsu.core.util.ext.end
import org.koitharu.kotatsu.core.util.ext.observe
import org.koitharu.kotatsu.core.util.ext.start
import org.koitharu.kotatsu.core.util.ext.systemBarsInsets
import org.koitharu.kotatsu.core.util.ext.viewLifecycleScope
import org.koitharu.kotatsu.databinding.FragmentSettingsSourcesBinding
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.parsers.model.ParserMangaSource
import org.koitharu.kotatsu.settings.sources.adapter.SourceConfigAdapter
import org.koitharu.kotatsu.settings.sources.adapter.SourceConfigListener
import org.koitharu.kotatsu.settings.sources.model.SourceConfigItem
import javax.inject.Inject

/**
 * The manage-sources list limited to the enabled sources. A source can be left out of "Find similar" here;
 * new sources have to be enabled in Manage sources first and then show up here on their own.
 */
@AndroidEntryPoint
class SimilarSourcesFragment :
    BaseFragment<FragmentSettingsSourcesBinding>(),
    SourceConfigListener,
    RecyclerViewOwner {

    @Inject
    lateinit var settings: AppSettings

    @Inject
    lateinit var sourcesRepository: MangaSourcesRepository

    private val content = MutableStateFlow<List<SourceConfigItem>>(emptyList())
    private var enabledSources: List<SourceItemData> = emptyList()
    private var excluded: Set<String> = emptySet()

    override val recyclerView: RecyclerView?
        get() = viewBinding?.recyclerView

    override fun onCreateViewBinding(
        inflater: LayoutInflater,
        container: ViewGroup?,
    ) = FragmentSettingsSourcesBinding.inflate(inflater, container, false)

    override fun onViewBindingCreated(
        binding: FragmentSettingsSourcesBinding,
        savedInstanceState: Bundle?,
    ) {
        super.onViewBindingCreated(binding, savedInstanceState)
        val sourcesAdapter = SourceConfigAdapter(this, showMenu = false)
        binding.recyclerView.setHasFixedSize(true)
        binding.recyclerView.adapter = sourcesAdapter
        content.observe(viewLifecycleOwner, sourcesAdapter)
        excluded = settings.similarExcludedSources
        viewLifecycleScope.launch {
            val skipNsfw = settings.isNsfwContentDisabled
            val pinned = sourcesRepository.getPinnedSources().map { it.name }.toSet()
            enabledSources = sourcesRepository.getEnabledSources()
                .filter { it.unwrap() is ParserMangaSource && (!skipNsfw || !it.isNsfw()) }
                .map { SourceItemData(it, it.name in pinned) }
            publish()
        }
    }

    override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
        val barsInsets = insets.systemBarsInsets
        val isPhone = !resources.getBoolean(R.bool.is_tablet)
        val isMaster = container?.id == R.id.container_master
        v.setPaddingRelative(
            if (isPhone && !isMaster) 0 else barsInsets.start(v),
            0,
            if (isPhone && isMaster) 0 else barsInsets.end(v),
            barsInsets.bottom,
        )
        return insets.consumeAllSystemBarsInsets()
    }

    override fun onResume() {
        super.onResume()
        activity?.setTitle(R.string.similar_sources)
    }

    override fun onItemEnabledChanged(item: SourceConfigItem.SourceItem, isEnabled: Boolean) {
        val name = item.source.name
        excluded = if (isEnabled) excluded - name else excluded + name
        settings.similarExcludedSources = excluded
        publish()
    }

    override fun onItemSettingsClick(item: SourceConfigItem.SourceItem) = Unit

    override fun onItemLiftClick(item: SourceConfigItem.SourceItem) = Unit

    override fun onItemShortcutClick(item: SourceConfigItem.SourceItem) = Unit

    override fun onItemPinClick(item: SourceConfigItem.SourceItem) = Unit

    override fun onCloseTip(tip: SourceConfigItem.Tip) = Unit

    private fun publish() {
        content.value = enabledSources.map {
            SourceConfigItem.SourceItem(
                source = it.source,
                isEnabled = it.source.name !in excluded,
                isDraggable = false,
                isAvailable = true,
                isPinned = it.isPinned,
                isDisableAvailable = true,
            )
        }
    }

    private data class SourceItemData(
        val source: MangaSource,
        val isPinned: Boolean,
    )
}
