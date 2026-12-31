package org.koitharu.kotatsu.search.ui.suggestion.adapter

import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import org.koitharu.kotatsu.core.ui.widgets.ChipsView
import org.koitharu.kotatsu.databinding.ItemSearchSuggestionTagsBinding
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.search.ui.suggestion.SearchSuggestionListener
import org.koitharu.kotatsu.search.ui.suggestion.model.SearchSuggestionItem

fun searchSuggestionContentFilterAD(
    listener: SearchSuggestionListener,
) = adapterDelegateViewBinding<SearchSuggestionItem.ContentFilter, SearchSuggestionItem, ItemSearchSuggestionTagsBinding>(
    { layoutInflater, parent -> ItemSearchSuggestionTagsBinding.inflate(layoutInflater, parent, false) },
) {
    // Anything that is not a type is the "All" chip
    binding.chipsGenres.onChipClickListener = ChipsView.OnChipClickListener { _, data ->
        listener.onContentTypeSelected(data as? ContentType)
    }

    bind {
        binding.chipsGenres.setChips(item.chips)
    }
}
