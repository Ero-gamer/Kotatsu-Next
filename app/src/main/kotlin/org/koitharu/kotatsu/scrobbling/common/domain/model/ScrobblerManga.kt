package org.koitharu.kotatsu.scrobbling.common.domain.model

import org.koitharu.kotatsu.list.ui.model.ListModel

data class ScrobblerManga(
    val id: Long,
    val name: String,
    val altName: String?,
    val cover: String?,
    val url: String,
    val isBestMatch: Boolean,
    /** More titles the service knows the work by (synonyms); used for matching only. */
    val extraTitles: List<String> = emptyList(),
    val popularity: Int = 0,
) : ListModel {

    override fun areItemsTheSame(other: ListModel): Boolean = other is ScrobblerManga && other.id == id

    override fun toString(): String = "ScrobblerManga #$id \"$name\" $url"
}
