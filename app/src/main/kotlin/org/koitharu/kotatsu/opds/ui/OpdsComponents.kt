package org.koitharu.kotatsu.opds.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.opds.data.OpdsCatalogue
import kotlin.coroutines.cancellation.CancellationException

/**
 * Loads a cover from the catalogue. The data is an android Uri on purpose: the app's image proxy only rewrites String
 * and HttpUrl data, and catalogue addresses must never be handed to a third-party proxy. The login is sent only to the
 * catalogue's own host.
 */
private suspend fun loadOpdsCover(
    context: Context,
    imageLoader: ImageLoader,
    catalogue: OpdsCatalogue?,
    url: String,
): ImageBitmap? {
    val auth = catalogue?.authHeaderFor(url)
    val request = ImageRequest.Builder(context)
        .data(Uri.parse(url))
        .size(COVER_WIDTH, COVER_HEIGHT)
        .allowHardware(false)
        .apply {
            if (auth != null) {
                httpHeaders(NetworkHeaders.Builder().set("Authorization", auth).build())
            }
        }
        .build()
    val image = (imageLoader.execute(request) as? SuccessResult)?.image ?: return null
    return withContext(Dispatchers.Default) {
        try {
            image.toBitmap().asImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }
}

/** A catalogue cover; [placeholderRes] is shown whole in the middle until (or unless) the picture loads. */
@Composable
internal fun OpdsCover(
    imageLoader: ImageLoader,
    catalogue: OpdsCatalogue?,
    url: String?,
    placeholderRes: Int,
    modifier: Modifier = Modifier,
    width: Dp = 52.dp,
    height: Dp = 74.dp,
) {
    val context = LocalContext.current
    val cover by produceState<ImageBitmap?>(null, url, catalogue, imageLoader) {
        value = null
        if (url != null) {
            value = loadOpdsCover(context, imageLoader, catalogue, url)
        }
    }
    Box(
        modifier
            .size(width, height)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = cover
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(width, height),
            )
        } else {
            Icon(
                painterResource(placeholderRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

private const val COVER_WIDTH = 360
private const val COVER_HEIGHT = 540
