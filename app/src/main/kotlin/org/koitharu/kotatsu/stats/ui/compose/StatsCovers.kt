package org.koitharu.kotatsu.stats.ui.compose

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.core.util.ext.mangaSourceExtra
import org.koitharu.kotatsu.parsers.model.MangaSource
import kotlin.coroutines.cancellation.CancellationException

/**
 * Loads series covers for the Wrap through the app's own image loader, so they share its disk
 * cache, proxy setting and network checks. Software bitmaps, because the share card draws the #1
 * cover onto a plain Canvas. A failed load (offline, gone) gives null and the slide keeps its
 * initials placeholder.
 */
class StatsCovers(
    private val context: Context,
    private val imageLoader: ImageLoader,
) {

    suspend fun load(url: String, source: MangaSource? = null): Bitmap? {
        val builder = ImageRequest.Builder(context)
            .data(url)
            // One size for every slot, so the story and the share card hit the same memory cache entry.
            .size(COVER_WIDTH, COVER_HEIGHT)
            .allowHardware(false)
        if (source != null) {
            builder.mangaSourceExtra(source)
        }
        val request = builder.build()
        val image = (imageLoader.execute(request) as? SuccessResult)?.image ?: return null
        // Off the main thread: an animated or vector cover is rasterised here. A cover that cannot
        // be turned into a bitmap leaves the placeholder rather than crashing the story.
        return withContext(Dispatchers.Default) {
            try {
                image.toBitmap()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }
    }

    companion object {

        const val COVER_WIDTH = 480
        const val COVER_HEIGHT = 720
    }
}

/** Null where no loader is provided (tests, previews): every cover then stays a placeholder. */
internal val LocalStatsCovers = staticCompositionLocalOf<StatsCovers?> { null }

/** The cover at [url], else at [fallbackUrl]; null until loaded or if neither can load. */
@Composable
internal fun rememberCover(
    url: String?,
    source: MangaSource? = null,
    fallbackUrl: String? = null,
): State<ImageBitmap?> {
    val covers = LocalStatsCovers.current
    return produceState<ImageBitmap?>(null, url, source, fallbackUrl, covers) {
        // produceState keeps its value across key changes: drop the previous title's cover first.
        value = null
        if (covers != null) {
            val bitmap = url?.let { covers.load(it, source) } ?: fallbackUrl?.let { covers.load(it, source) }
            value = bitmap?.asImageBitmap()
        }
    }
}
