package org.koitharu.kotatsu.core.image.codecs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.request.allowRgb565
import coil3.request.bitmapConfig
import coil3.size.Scale
import coil3.size.pxOrElse
import kotlinx.coroutines.runInterruptible
import org.koitharu.kotatsu.core.image.ImageFormat
import org.koitharu.kotatsu.core.image.ImageFormatProbe
import org.koitharu.kotatsu.core.image.ZipEntryMetadata
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/** Largest animation frame buffers (per bitmap, in pixels); animations are scaled down to fit. */
private const val ANIMATION_MAX_PIXELS = 2_500_000
private const val ANIMATION_MAX_PIXELS_SAVER = 1_000_000

/** Animations from larger files are not played (static first frame instead). */
private const val ANIMATION_MAX_FILE = 48L * 1024 * 1024

private const val COPY_BUFFER = 64 * 1024

/** Largest still JPEG XL file copied out of an archive for decoding. */
private const val STILL_MAX_FILE = 128L * 1024 * 1024

/** Largest still JPEG XL decoded in one piece (64 MB of ARGB_8888); anything bigger is downsampled. */
private const val STILL_MAX_PIXELS = 16_000_000

/** Smallest power-of-two sample so that `width * height / sample^2 <= maxPixels`. */
internal fun sampleFor(width: Int, height: Int, maxPixels: Int): Int {
    var sample = 1
    while ((width.toLong() / sample) * (height.toLong() / sample) > maxPixels) sample *= 2
    return sample
}

/**
 * Runs [open] on a local file holding this image. A plain file is used as it is. An entry of a local archive
 * (CBZ) is copied to a throw-away cache file first: native codecs need a real file, and the copy is read
 * independently of Coil's own (consumed-once) source. The copy is deleted when [open] returns, which is safe
 * because every opener takes its own file descriptor or mapping.
 */
internal fun <T : Any> ImageSource.withLocalFile(context: Context, maxBytes: Long, open: (File) -> T?): T? {
    // Archive entries first: Coil also reports a (non-existent) path for them, so check the metadata before it
    val meta = metadata as? ZipEntryMetadata
    if (meta == null) return fileOrNull()?.let { open(it.toFile()) }
    val dir = File(context.cacheDir, "img_spool")
    if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) return null
    val tmp = try {
        File.createTempFile("src", ".bin", dir)
    } catch (_: IOException) {
        return null
    }
    return try {
        val copied = try {
            ZipFile(meta.archive).use { zip ->
                val entry = zip.getEntry(meta.entry)
                if (entry == null || entry.size !in 1..maxBytes) {
                    false
                } else {
                    zip.getInputStream(entry).use { input ->
                        tmp.outputStream().use { out ->
                            // The declared size can lie (zip bomb): stop at the limit
                            val buf = ByteArray(COPY_BUFFER)
                            var total = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > maxBytes) throw IOException("Entry is larger than $maxBytes bytes")
                                out.write(buf, 0, n)
                            }
                        }
                    }
                    true
                }
            }
        } catch (_: IOException) {
            false
        }
        if (copied) open(tmp) else null
    } finally {
        tmp.delete()
    }
}

/** Plays animated JPEG XL / APNG / GIF / WebP / AVIF when the request allows animation (wrap in the gating factory). */
class NativeAnimatedDecoder private constructor(
    private val image: FrameSource,
    private val config: Bitmap.Config,
    private val maxPixels: Int,
) : Decoder {

    override suspend fun decode(): DecodeResult {
        val sample = sampleFor(image.width, image.height, maxPixels)
        val drawable = NativeAnimatedDrawable(image, sample, config)
        // Not shareable: the drawable is stateful, so it must never come out of the memory cache twice.
        return DecodeResult(image = drawable.asImage(shareable = false), isSampled = sample > 1)
    }

    class Factory(private val isMemorySaver: () -> Boolean) : Decoder.Factory {

        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
            val image = result.source.withLocalFile<FrameSource>(options.context, ANIMATION_MAX_FILE) { file ->
                if (file.length() > ANIMATION_MAX_FILE) return@withLocalFile null
                val info = ImageFormatProbe.probe(file)
                if (!info.animated) return@withLocalFile null
                when (info.format) {
                    ImageFormat.JXL, ImageFormat.PNG, ImageFormat.GIF ->
                        if (NativeCodecs.isAvailable) NativeImage.open(file) else null

                    ImageFormat.WEBP -> WebpFrameSource.open(file)

                    ImageFormat.AVIF -> AvifFrameSource.open(file)

                    else -> null
                }
            } ?: return null
            if (!image.isAnimated) {
                image.close()
                return null
            }
            val saver = isMemorySaver()
            val config = if (saver && !image.hasAlpha) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            return NativeAnimatedDecoder(
                image = image,
                config = config,
                maxPixels = if (saver) ANIMATION_MAX_PIXELS_SAVER else ANIMATION_MAX_PIXELS,
            )
        }
    }
}

/** Decodes (the first frame of) JPEG XL images for thumbnails, covers and previews. */
class NativeStillDecoder private constructor(
    private val image: NativeImage,
    private val options: Options,
) : Decoder {

    override suspend fun decode(): DecodeResult = runInterruptible {
        try {
            val width = options.size.width.pxOrElse { image.width }
            val height = options.size.height.pxOrElse { image.height }
            var sample = DecodeUtils.calculateInSampleSize(image.width, image.height, width, height, Scale.FIT)
            sample = Integer.highestOneBit(sample.coerceAtLeast(1))
            sample = maxOf(sample, sampleFor(image.width, image.height, STILL_MAX_PIXELS))
            // Coil keeps `allowRgb565` (the app-wide low-RAM switch) apart from an explicit bitmapConfig.
            val config = if ((options.bitmapConfig == Bitmap.Config.RGB_565 || options.allowRgb565) && !image.hasAlpha) {
                Bitmap.Config.RGB_565
            } else {
                Bitmap.Config.ARGB_8888
            }
            val bitmap = image.decode(0, Rect(0, 0, image.width, image.height), sample, config)
                ?: throw java.io.IOException("JPEG XL decode failed")
            DecodeResult(image = bitmap.asImage(), isSampled = sample > 1)
        } finally {
            image.close()
        }
    }

    class Factory : Decoder.Factory {

        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
            if (!NativeCodecs.isAvailable) return null
            val image = result.source.withLocalFile<NativeImage>(options.context, STILL_MAX_FILE) { file ->
                if (ImageFormatProbe.probe(file).format != ImageFormat.JXL) null else NativeImage.open(file)
            } ?: return null
            return NativeStillDecoder(image, options)
        }
    }
}
