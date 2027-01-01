package org.koitharu.kotatsu.core.db

import android.database.DatabaseUtils.sqlEscapeString
import org.koitharu.kotatsu.core.parser.bundle.ActiveParsers
import org.koitharu.kotatsu.parsers.model.ContentType

/** The manga table stores no type: it is that of the source. `0` (nothing) when no source declares [contentType]. */
internal fun contentTypeCondition(contentType: ContentType): String {
    val sources = ActiveParsers.sources.filter { it.contentType == contentType }
    if (sources.isEmpty()) return "0"
    return sources.joinToString(prefix = "manga.source IN (", postfix = ")") { sqlEscapeString(it.name) }
}
