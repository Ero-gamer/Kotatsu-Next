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

    private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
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
                header.startsWith(0xFF, 0xD8, 0xFF) -> if (!raf.tailContains(length, JPEG_TAIL_BYTES, byteArrayOf(0xFF.toByte(), 0xD9.toByte()))) {
                    throw IOException("Truncated JPEG image: ${file.name}")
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

    private fun RandomAccessFile.tailContains(length: Long, window: Int, needle: ByteArray): Boolean {
        val size = minOf(length, window.toLong()).toInt()
        val tail = ByteArray(size)
        seek(length - size)
        readFully(tail)
        for (i in 0..tail.size - needle.size) {
            if (needle.indices.all { tail[i + it] == needle[it] }) return true
        }
        return false
    }
}
