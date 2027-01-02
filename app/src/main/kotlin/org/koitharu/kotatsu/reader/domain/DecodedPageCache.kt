package org.koitharu.kotatsu.reader.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import android.os.Process
import androidx.core.net.toFile
import com.davemorrissey.labs.subscaleview.decoder.BitmapQuality
import com.davemorrissey.labs.subscaleview.decoder.DecoderFactory
import com.davemorrissey.labs.subscaleview.decoder.ImageDecoder
import com.davemorrissey.labs.subscaleview.decoder.ImageRegionDecoder
import com.davemorrissey.labs.subscaleview.decoder.SkiaImageDecoder
import kotlinx.coroutines.CancellationException
import org.koitharu.kotatsu.core.image.ImageFormat
import org.koitharu.kotatsu.core.image.ImageFormatProbe
import org.koitharu.kotatsu.core.image.ImageInfo
import org.koitharu.kotatsu.core.image.ImageInspector
import org.koitharu.kotatsu.core.image.codecs.AvifAwareImageDecoder
import org.koitharu.kotatsu.core.image.codecs.NativeAwareImageDecoder
import org.koitharu.kotatsu.core.util.ext.isFileUri
import org.koitharu.kotatsu.core.util.ext.isLowRamDevice
import org.koitharu.kotatsu.core.util.ext.isZipUri
import org.koitharu.kotatsu.core.util.ext.printStackTraceDebug
import org.koitharu.kotatsu.core.util.ext.ramAvailable
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantReadWriteLock
import java.util.zip.ZipFile
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * Optional (off by default) store of whole pages decoded ahead of the reader. The reader's decoders and the
 * hidden-image scan read from it instead of decoding the file again.
 *
 * Every bitmap counts against the memory limit until it is really gone, including one that has been pushed out of
 * the cache while a page view still draws from it.
 */
object DecodedPageCache {

    private const val MAX_PIXELS = 20_000_000L
    private const val RAM_HEADROOM_BYTES = 96L * 1024 * 1024
    private const val HEAD_PROBE_BYTES = 64 * 1024

    private data class Key(val uri: String, val stamp: Long, val config: Bitmap.Config)

    private class Entry(val bitmap: Bitmap) {
        val bytes = bitmap.allocationByteCount.toLong()
        var refs = 0
        var evicted = false
    }

    private class Pending(val threadId: Int) {
        val done = CountDownLatch(1)
    }

    private val lock = Any()
    private val cache = LinkedHashMap<Key, Entry>(4, 0.75f, true)
    private val pending = HashMap<Key, Pending>()
    private var liveBytes = 0L

    // Moves on with every clear(), so a decode that was running across one does not fill the cache again
    private var generation = 0

    @Volatile
    private var maxBytes = 0L

    @Volatile
    private var waitMs = 0L

    /** The pixel format the reader last asked for: pages are decoded ahead in the same one. */
    @Volatile
    var readerConfig: Bitmap.Config = Bitmap.Config.ARGB_8888

    val isEnabled: Boolean
        get() = maxBytes > 0L

    /** @param limitBytes 0 turns the feature off and frees what is held */
    fun configure(limitBytes: Long, maxWaitMs: Long) {
        waitMs = maxWaitMs
        val isShrunk = limitBytes < maxBytes
        maxBytes = limitBytes
        if (isShrunk) {
            clear()
        }
    }

    fun clear() = synchronized(lock) {
        generation++
        val iterator = cache.values.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            iterator.remove()
            evictLocked(entry)
        }
    }

    /**
     * Decodes [uri] on the calling thread into the cache. JPEG is left alone (its regions are already fast), as are
     * animations. Any failure is ignored: the reader then decodes the page as usual.
     */
    fun predecode(context: Context, uri: Uri) {
        if (!isEnabled || context.isLowRamDevice() || !(uri.isFileUri() || uri.isZipUri())) return
        val config = readerConfig
        val key = keyOf(uri, config) ?: return
        var startGeneration = 0
        val task = synchronized(lock) {
            if (cache.containsKey(key) || pending.containsKey(key)) return
            startGeneration = generation
            Pending(Process.myTid()).also { pending[key] = it }
        }
        val priority = Process.getThreadPriority(task.threadId)
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            val info = probe(uri)
            if (info.format == ImageFormat.JPEG || info.format == ImageFormat.GIF || info.animated) return
            val pixels = info.width.toLong() * info.height
            val estimate = pixels * if (config == Bitmap.Config.RGB_565 && info.hasAlpha == false) 2 else 4
            if (pixels !in 1..MAX_PIXELS || context.ramAvailable < estimate + RAM_HEADROOM_BYTES) return
            // last, as it evicts: nothing is given up for a page that is then not decoded
            if (!makeRoom(estimate)) return
            val bitmap = newImageDecoder(config).decode(context, uri, 1)
            synchronized(lock) {
                val entry = Entry(bitmap)
                // checked again: the real size is only known now, and the feature may have been turned off meanwhile
                if (generation == startGeneration && makeRoom(entry.bytes)) {
                    cache[key] = entry
                    liveBytes += entry.bytes
                } else {
                    bitmap.recycle()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTraceDebug()
        } catch (e: OutOfMemoryError) {
            e.printStackTraceDebug()
            clear()
        } finally {
            Process.setThreadPriority(priority)
            synchronized(lock) { pending.remove(key) }
            task.done.countDown()
        }
    }

    /** The header only, for a plain file or an archive entry. */
    fun probe(uri: Uri): ImageInfo = when {
        uri.isFileUri() -> ImageFormatProbe.probe(uri.toFile())

        uri.isZipUri() -> ZipFile(uri.schemeSpecificPart).use { zip ->
            val head = ByteArray(HEAD_PROBE_BYTES)
            val read = zip.getInputStream(zip.getEntry(uri.fragment)).use { ImageInspector.readHead(it, head) }
            ImageFormatProbe.probe(head, read, truncated = true)
        }

        else -> ImageInfo.UNKNOWN
    }

    /** A copy of the whole cached page scaled down by [sampleSize], owned by the caller; null when not cached. */
    fun copyOf(uri: Uri, config: Bitmap.Config, sampleSize: Int): Bitmap? {
        val entry = acquire(uri, config, wait = false) ?: return null
        return try {
            crop(entry.bitmap, Rect(0, 0, entry.bitmap.width, entry.bitmap.height), sampleSize)
        } finally {
            release(entry)
        }
    }

    private fun acquire(uri: Uri, config: Bitmap.Config, wait: Boolean): Entry? {
        if (!isEnabled) return null
        val key = keyOf(uri, config) ?: return null
        val task = synchronized(lock) {
            findLocked(key)?.let { return it.also { e -> e.refs++ } }
            pending[key]
        } ?: return null
        if (!wait || waitMs <= 0L) return null
        // Someone is waiting now, so the background decode must not be starved by the scheduler
        runCatching { Process.setThreadPriority(task.threadId, Process.THREAD_PRIORITY_DEFAULT) }
        try {
            task.done.await(waitMs, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            return null
        }
        return synchronized(lock) { findLocked(key)?.also { it.refs++ } }
    }

    // A 32-bit page serves a 16-bit request (the hidden-image scan), not the other way round
    private fun findLocked(key: Key): Entry? = cache[key] ?: if (key.config == Bitmap.Config.RGB_565) cache[key.copy(config = Bitmap.Config.ARGB_8888)] else null

    private fun release(entry: Entry) = synchronized(lock) {
        entry.refs--
        if (entry.evicted && entry.refs == 0) {
            recycleLocked(entry)
        }
    }

    /** Hands the bitmap itself over, for the whole-image path, if nothing else is reading it. */
    private fun take(uri: Uri, config: Bitmap.Config): Bitmap? {
        val entry = acquire(uri, config, wait = true) ?: return null
        synchronized(lock) {
            val key = cache.entries.firstOrNull { it.value === entry }?.key
            if (key != null && key.config == config && entry.refs == 1) {
                cache.remove(key)
                liveBytes -= entry.bytes
                return entry.bitmap
            }
        }
        return try {
            entry.bitmap.copy(config, false)
        } finally {
            release(entry)
        }
    }

    private fun makeRoom(bytes: Long): Boolean = synchronized(lock) {
        val iterator = cache.values.iterator()
        while (liveBytes + bytes > maxBytes && iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.refs == 0) {
                iterator.remove()
                evictLocked(entry)
            }
        }
        liveBytes + bytes <= maxBytes
    }

    private fun evictLocked(entry: Entry) {
        entry.evicted = true
        if (entry.refs == 0) {
            recycleLocked(entry)
        }
    }

    private fun recycleLocked(entry: Entry) {
        if (!entry.bitmap.isRecycled) {
            liveBytes -= entry.bytes
            entry.bitmap.recycle()
        }
    }

    // Size and time are part of the key, so a page that was downloaded again is not served from its old pixels
    private fun keyOf(uri: Uri, config: Bitmap.Config): Key? {
        val path = if (uri.isFileUri() || uri.isZipUri()) uri.schemeSpecificPart else return null
        val file = File(path)
        return Key(uri.toString(), file.lastModified() * 31 + file.length(), config)
    }

    private fun crop(source: Bitmap, region: Rect, sampleSize: Int): Bitmap {
        val rect = Rect(region)
        check(rect.intersect(0, 0, source.width, source.height)) { "Empty region $region" }
        val scale = 1f / sampleSize.coerceAtLeast(1)
        val matrix = Matrix().apply { setScale(scale, scale) }
        // createBitmap keeps the colour space, but gives the source itself back for its whole area
        val out = Bitmap.createBitmap(source, rect.left, rect.top, rect.width(), rect.height(), matrix, true)
        return if (out === source) source.copy(source.config ?: Bitmap.Config.ARGB_8888, false) else out
    }

    private fun newImageDecoder(config: Bitmap.Config): ImageDecoder {
        val quality = if (config == Bitmap.Config.RGB_565) BitmapQuality.MEMORY_SAVING else BitmapQuality.STANDARD
        return NativeAwareImageDecoder.Factory(AvifAwareImageDecoder.Factory(SkiaImageDecoder.Factory(quality))).make()
    }

    /** Answers for a page that is already decoded; everything else goes to [delegate] untouched. */
    private class RegionDecoder(
        private val delegate: ImageRegionDecoder,
        private val config: Bitmap.Config,
    ) : ImageRegionDecoder {

        private val guard = ReentrantReadWriteLock()
        private var entry: Entry? = null

        @Volatile
        private var recycled = false

        override fun init(context: Context, uri: Uri): Point {
            readerConfig = config
            val cached = acquire(uri, config, wait = true) ?: return delegate.init(context, uri)
            guard.write {
                if (recycled) {
                    release(cached)
                    error("Decoder recycled")
                }
                entry = cached
            }
            return Point(cached.bitmap.width, cached.bitmap.height)
        }

        override fun decodeRegion(sRect: Rect, sampleSize: Int): Bitmap = guard.read {
            val cached = entry
            if (cached != null) crop(cached.bitmap, sRect, sampleSize) else delegate.decodeRegion(sRect, sampleSize)
        }

        override val isReady: Boolean
            get() = !recycled && (entry != null || delegate.isReady)

        override val isRegionDecodeCheap: Boolean
            get() = entry != null || delegate.isRegionDecodeCheap

        override fun recycle() {
            guard.write {
                recycled = true
                entry?.let { release(it) }
                entry = null
            }
            delegate.recycle()
        }
    }

    class RegionFactory(
        private val base: DecoderFactory<out ImageRegionDecoder>,
    ) : DecoderFactory<ImageRegionDecoder> {

        override val bitmapConfig: Bitmap.Config?
            get() = base.bitmapConfig

        override fun make(): ImageRegionDecoder = RegionDecoder(base.make(), base.bitmapConfig ?: Bitmap.Config.ARGB_8888)
    }

    class ImageFactory(
        private val base: DecoderFactory<out ImageDecoder>,
    ) : DecoderFactory<ImageDecoder> {

        override val bitmapConfig: Bitmap.Config?
            get() = base.bitmapConfig

        override fun make(): ImageDecoder {
            val inner = base.make()
            val config = base.bitmapConfig ?: Bitmap.Config.ARGB_8888
            return object : ImageDecoder {
                override fun decode(context: Context, uri: Uri, sampleSize: Int): Bitmap = (if (sampleSize <= 1) take(uri, config) else null) ?: inner.decode(context, uri, sampleSize)
            }
        }
    }
}
