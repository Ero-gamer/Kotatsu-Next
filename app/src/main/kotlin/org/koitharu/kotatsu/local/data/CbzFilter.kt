package org.koitharu.kotatsu.local.data

import java.io.File

private fun isZipExtension(ext: String?): Boolean = ext.equals("cbz", ignoreCase = true) || ext.equals("zip", ignoreCase = true)

fun hasZipExtension(string: String): Boolean {
    val ext = string.substringAfterLast('.', "")
    return isZipExtension(ext)
}

val File.isZipArchive: Boolean
    get() = isFile && isZipExtension(extension)

private fun isEpubExtension(ext: String?): Boolean = ext.equals("epub", ignoreCase = true)

fun hasEpubExtension(string: String): Boolean = isEpubExtension(string.substringAfterLast('.', ""))

/**
 * An EPUB, read as a comic whose pages are the pictures of the book. It is not a [isZipArchive]: the cbz tools that
 * rewrite archives (optimizing, repacking) must never touch a book.
 */
val File.isEpubFile: Boolean
    get() = isFile && isEpubExtension(extension)
