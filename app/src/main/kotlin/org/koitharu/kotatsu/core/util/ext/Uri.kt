package org.koitharu.kotatsu.core.util.ext

import android.net.Uri
import androidx.core.net.toUri
import okio.Path
import java.io.File

const val URI_SCHEME_ZIP = "file+zip"
private const val URI_SCHEME_FILE = "file"
private const val URI_SCHEME_HTTP = "http"
private const val URI_SCHEME_HTTPS = "https"
private const val URI_SCHEME_LEGACY_CBZ = "cbz"
private const val URI_SCHEME_LEGACY_ZIP = "zip"

fun Uri.isZipUri() = scheme.let {
    it == URI_SCHEME_ZIP || it == URI_SCHEME_LEGACY_CBZ || it == URI_SCHEME_LEGACY_ZIP
}

fun Uri.isFileUri() = scheme == URI_SCHEME_FILE

/**
 * Whether [this] is the address of a page kept on the device (a file or an entry of a downloaded archive) rather than
 * a path of some site. Such an address is never the parser's to resolve: it would be made into a url of the site.
 */
fun String.isOfflinePageUrl(): Boolean = startsWith("$URI_SCHEME_ZIP:") ||
    startsWith("$URI_SCHEME_FILE:") ||
    startsWith("$URI_SCHEME_LEGACY_CBZ:") ||
    startsWith("$URI_SCHEME_LEGACY_ZIP:")

fun Uri.isNetworkUri() = scheme.let {
    it == URI_SCHEME_HTTP || it == URI_SCHEME_HTTPS
}

fun File.toZipUri(entryPath: String): Uri = "$URI_SCHEME_ZIP://$absolutePath#$entryPath".toUri()

fun File.toZipUri(entryPath: Path?): Uri = toZipUri(entryPath?.toString()?.removePrefix(Path.DIRECTORY_SEPARATOR).orEmpty())

fun String.toUriOrNull() = if (isEmpty()) null else this.toUri()

fun File.toUri(fragment: String?): Uri = toUri().run {
    if (fragment != null) {
        buildUpon().fragment(fragment).build()
    } else {
        this
    }
}
