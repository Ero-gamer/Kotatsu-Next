package org.koitharu.kotatsu.settings.sources.adapter

import org.koitharu.kotatsu.core.ui.ReorderableListAdapter
import org.koitharu.kotatsu.settings.sources.model.SourceConfigItem

class SourceConfigAdapter(
    listener: SourceConfigListener,
    showMenu: Boolean = true,
) : ReorderableListAdapter<SourceConfigItem>() {

    init {
        with(delegatesManager) {
            addDelegate(sourceConfigItemDelegate2(listener, showMenu))
            addDelegate(sourceConfigEmptySearchDelegate())
            addDelegate(sourceConfigTipDelegate(listener))
        }
    }
}
