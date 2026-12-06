package org.koitharu.kotatsu.core.image

import android.net.Uri
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.toAndroidUri
import kotlinx.coroutines.runInterruptible
import okio.Path.Companion.toPath
import okio.openZip
import java.io.File
import org.koitharu.kotatsu.core.util.MimeTypes
import org.koitharu.kotatsu.core.util.ext.isZipUri
import coil3.Uri as CoilUri

/** Tells decoders which archive entry a [CbzFetcher] source is, so native codecs can read it independently. */
class ZipEntryMetadata(val archive: File, val entry: String) : ImageSource.Metadata()

class CbzFetcher(
    private val uri: Uri,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch() = runInterruptible {
        val filePath = uri.schemeSpecificPart.toPath()
        val entryName = requireNotNull(uri.fragment)
        val fs = options.fileSystem.openZip(filePath)
        SourceFetchResult(
            source = ImageSource(entryName.toPath(), fs, metadata = ZipEntryMetadata(File(uri.schemeSpecificPart), entryName)),
            mimeType = MimeTypes.getMimeTypeFromExtension(entryName)?.toString(),
            dataSource = DataSource.DISK,
        )
    }

    class Factory : Fetcher.Factory<CoilUri> {

        override fun create(
            data: CoilUri,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher? {
            val androidUri = data.toAndroidUri()
            return if (androidUri.isZipUri()) {
                CbzFetcher(androidUri, options)
            } else {
                null
            }
        }
    }
}
