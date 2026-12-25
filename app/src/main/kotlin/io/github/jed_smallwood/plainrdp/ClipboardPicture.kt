package io.github.jed_smallwood.plainrdp

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Pictures between Android's clipboard and the computer's. All of it is slow: not for the main thread. */
object ClipboardPicture {
    /** Most pixels in a picture for the computer. Larger ones, such as photos, are shrunk. */
    private const val MAX_PIXELS = 20_000_000L

    /** Saves a picture from the computer as a PNG. */
    @Throws(IOException::class)
    fun save(picture: ByteArray, dib: Boolean, file: File) {
        if (!dib) {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(picture, 0, picture.size, size)
            if (size.outMimeType != "image/png") throw IOException("Not a PNG")
            return file.writeBytes(picture)
        }
        val from = Dib.parse(picture) ?: throw IOException("Not a bitmap that can be read")
        val bitmap = Bitmap.createBitmap(from.width, from.height, Bitmap.Config.ARGB_8888)
        val row = IntArray(from.width)
        for (y in 0 until from.height) {
            from.readRow(y, row)
            bitmap.setPixels(row, 0, from.width, 0, y, from.width, 1)
        }
        file.outputStream().use {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("Can't save it")
        }
        bitmap.recycle()
    }

    @Throws(IOException::class)
    fun load(resolver: ContentResolver, uri: Uri, dib: Boolean): ByteArray {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            // Hardware bitmaps don't give their pixels.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            var sample = 1
            while (info.size.width.toLong() * info.size.height / sample / sample > MAX_PIXELS) sample *= 2
            decoder.setTargetSampleSize(sample)
        }
        val out = if (dib) {
            Dib.write(bitmap.width, bitmap.height) { y, row ->
                bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            }
        } else {
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }
        bitmap.recycle()
        return out
    }
}

/**
 * A Windows bitmap as on the clipboard: a header, then rows of pixels. It comes
 * from the computer, so every size is checked before anything is read.
 */
class Dib private constructor(
    private val bytes: ByteArray,
    val width: Int,
    val height: Int,
    private val start: Int,
    private val step: Int,
    private val bottomUp: Boolean,
) {
    private val stride = stride(width, step)

    /** 32-bit ones usually leave the fourth byte zero. It's only the alpha if some pixel has one. */
    private val hasAlpha = step == 4 &&
        (start + 3 until start + stride * height step 4).any { bytes[it] != 0.toByte() }

    /** Row [y] from the top, as ARGB. */
    fun readRow(y: Int, row: IntArray) {
        var i = start + (if (bottomUp) height - 1 - y else y) * stride
        for (x in 0 until width) {
            val alpha = if (hasAlpha) byte(i + 3) else 255
            row[x] = (alpha shl 24) or (byte(i + 2) shl 16) or (byte(i + 1) shl 8) or byte(i)
            i += step
        }
    }

    private fun byte(i: Int) = bytes[i].toInt() and 0xFF

    companion object {
        private const val HEADER = 40
        private const val MAX_SIDE = 16384
        private const val BI_RGB = 0
        private const val BI_BITFIELDS = 3

        /** Rows are padded to four bytes. */
        private fun stride(width: Int, step: Int) = (width * step + 3) / 4 * 4

        /** Reads 24- and 32-bit bitmaps in the usual BGR order. Null for others, and broken ones. */
        fun parse(bytes: ByteArray): Dib? {
            if (bytes.size < HEADER) return null
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val header = data.getInt(0)
            val width = data.getInt(4)
            val height = data.getInt(8)
            val bits = data.getShort(14).toInt()
            val compression = data.getInt(16)
            val colors = data.getInt(32)
            if (header !in HEADER..bytes.size || colors !in 0..256) return null
            if (width !in 1..MAX_SIDE || height == 0 || height !in -MAX_SIDE..MAX_SIDE) return null
            if (bits != 24 && bits != 32) return null
            val masks = when (compression) {
                BI_RGB -> 0
                // After a short header; longer ones have them inside.
                BI_BITFIELDS -> if (header == HEADER) 12 else 0
                else -> return null
            }
            val rows = if (height < 0) -height else height
            val start = header + masks + colors * 4
            if (start + stride(width, bits / 8).toLong() * rows > bytes.size) return null
            return Dib(bytes, width, rows, start, bits / 8, bottomUp = height > 0)
        }

        /** Makes a 24-bit one. [readRow] fills in a row, from the top, as ARGB. */
        fun write(width: Int, height: Int, readRow: (y: Int, row: IntArray) -> Unit): ByteArray {
            val stride = stride(width, 3)
            val bytes = ByteArray(HEADER + stride * height)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(HEADER).putInt(width).putInt(height)
                .putShort(1).putShort(24).putInt(BI_RGB).putInt(stride * height)
            val row = IntArray(width)
            for (y in 0 until height) {
                readRow(y, row)
                var i = HEADER + (height - 1 - y) * stride
                for (color in row) {
                    // Transparent parts go on white, as Windows shows them.
                    val alpha = color ushr 24
                    for (shift in 0..16 step 8) {
                        val c = (color shr shift) and 0xFF
                        bytes[i++] = ((c * alpha + 255 * (255 - alpha)) / 255).toByte()
                    }
                }
            }
            return bytes
        }
    }
}
