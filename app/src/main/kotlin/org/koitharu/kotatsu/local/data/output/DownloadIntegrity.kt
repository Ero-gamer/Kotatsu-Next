package org.koitharu.kotatsu.local.data.output

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Catches truncated downloads: a connection that drops mid-body still ends the stream without an error.
 * Only formats whose end is easy to tell are checked; any other format passes untouched, so a format
 * the app can decode is never rejected here.
 */
object DownloadIntegrity {

    private const val JPEG_TAIL_BYTES = 64 * 1024
    private const val SMALL_TAIL_BYTES = 64
    private const val HEADER_BYTES = 12
    private const val JPEG_NO_SCAN = -1L

    private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val JPEG_EOI = byteArrayOf(0xFF.toByte(), 0xD9.toByte())
    private val PNG_IEND = byteArrayOf(0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte())

    /**
     * @param expectedContentLength the server's `Content-Length` of the body, or -1 when unknown
     * @throws IOException when the file is empty, shorter than announced, or visibly cut off
     */
    @Throws(IOException::class)
    fun verifyImageFile(file: File, expectedContentLength: Long = -1L) {
        val length = file.length()
        if (length <= 0L) throw IOException("Downloaded image is empty: ${file.name}")
        if (expectedContentLength >= 0L && length != expectedContentLength) {
            throw IOException("Incomplete download of ${file.name}: expected $expectedContentLength bytes, got $length")
        }
        // no supported image format fits in fewer bytes: a recognizable header may have been cut off
        if (length < HEADER_BYTES) throw IOException("Downloaded image is too short: ${file.name} ($length bytes)")
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(HEADER_BYTES)
            raf.readFully(header)
            when {
                header.startsWith(0xFF, 0xD8, 0xFF) -> {
                    // an EOI inside the EXIF thumbnail does not end the picture: only one after the scan counts
                    val scanStart = raf.findJpegScanStart(length)
                    if (scanStart == JPEG_NO_SCAN || !raf.tailContains(length, JPEG_TAIL_BYTES, JPEG_EOI, scanStart)) {
                        throw IOException("Truncated JPEG image: ${file.name}")
                    }
                }

                PNG_MAGIC.indices.all { header[it] == PNG_MAGIC[it] } -> if (!raf.tailContains(length, SMALL_TAIL_BYTES, PNG_IEND)) {
                    throw IOException("Truncated PNG image: ${file.name}")
                }

                header.isWebp() -> {
                    val expected = readLittleEndianUInt32(header, 4) + 8L
                    if (length < expected) {
                        throw IOException("Truncated WebP image: ${file.name} (expected $expected bytes, got $length)")
                    }
                }
            }
        }
    }

    private fun ByteArray.startsWith(vararg prefix: Int): Boolean = size >= prefix.size && prefix.indices.all { this[it] == prefix[it].toByte() }

    private fun ByteArray.isWebp(): Boolean = size >= 12 &&
        this[0] == 'R'.code.toByte() && this[1] == 'I'.code.toByte() &&
        this[2] == 'F'.code.toByte() && this[3] == 'F'.code.toByte() &&
        this[8] == 'W'.code.toByte() && this[9] == 'E'.code.toByte() &&
        this[10] == 'B'.code.toByte() && this[11] == 'P'.code.toByte()

    private fun readLittleEndianUInt32(data: ByteArray, offset: Int): Long = (data[offset].toLong() and 0xFF) or
        ((data[offset + 1].toLong() and 0xFF) shl 8) or
        ((data[offset + 2].toLong() and 0xFF) shl 16) or
        ((data[offset + 3].toLong() and 0xFF) shl 24)

    /**
     * Walks the marker segments up to the first start-of-scan and returns where its data begins. Returns
     * [JPEG_NO_SCAN] when the file ends before any scan, and 0 when the layout is not one it understands.
     */
    private fun RandomAccessFile.findJpegScanStart(length: Long): Long {
        var pos = 2L
        val head = ByteArray(4)
        while (pos + 4 <= length) {
            seek(pos)
            readFully(head)
            // not a layout this walk understands: fall back to looking for an end marker anywhere
            if (head[0] != 0xFF.toByte()) return 0L
            val marker = head[1].toInt() and 0xFF
            when {
                marker == 0xFF -> pos += 1

                // fill byte
                marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7 -> pos += 2

                marker == 0xD9 -> return JPEG_NO_SCAN

                else -> {
                    val segmentLength = ((head[2].toInt() and 0xFF) shl 8) or (head[3].toInt() and 0xFF)
                    if (segmentLength < 2) return 0L
                    pos += 2 + segmentLength
                    if (marker == 0xDA) return if (pos <= length) pos else JPEG_NO_SCAN
                }
            }
        }
        return JPEG_NO_SCAN
    }

    private fun RandomAccessFile.tailContains(length: Long, window: Int, needle: ByteArray, notBefore: Long = 0L): Boolean {
        val start = maxOf(length - window, notBefore, 0L)
        val size = (length - start).toInt()
        if (size < needle.size) return false
        val tail = ByteArray(size)
        seek(start)
        readFully(tail)
        for (i in 0..tail.size - needle.size) {
            if (needle.indices.all { tail[i + it] == needle[it] }) return true
        }
        return false
    }
}
