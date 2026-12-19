package org.koitharu.kotatsu.local.data.output

import androidx.core.net.toFile
import androidx.core.net.toUri
import org.koitharu.kotatsu.core.model.isLocal
import org.koitharu.kotatsu.local.data.isEpubFile
import org.koitharu.kotatsu.parsers.model.Manga

class LocalMangaUtil(
    private val manga: Manga,
) {

    init {
        require(manga.isLocal) { "Expected LOCAL source but ${manga.source} found" }
    }

    suspend fun deleteChapters(ids: Set<Long>) {
        val file = manga.url.toUri().toFile()
        // The only chapter of a book is the whole book: rewriting it as a manga archive would destroy it
        if (file.isEpubFile) {
            throw UnsupportedOperationException("Chapters of an EPUB book cannot be deleted")
        }
        if (file.isDirectory) {
            LocalMangaDirOutput(file, manga).use { output ->
                output.deleteChapters(ids)
                output.finish()
            }
        } else {
            LocalMangaZipOutput.filterChapters(file, manga, ids)
        }
    }
}
