package io.github.jed_smallwood.plainrdp

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/** The app's own copies of the pictures chosen as avatars, small and square. */
class AvatarFiles(private val folder: File) {
    private val loaded = mutableMapOf<String, Bitmap?>()

    /** Null if it can't be read. */
    fun load(name: String): Bitmap? = loaded.getOrPut(name) {
        try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(folder, name)))
        } catch (_: IOException) {
            null
        }
    }

    /** Returns the new file's name. */
    @Throws(IOException::class)
    fun add(picture: Bitmap): String {
        val name = "${UUID.randomUUID()}.png"
        val file = File(folder, name)
        folder.mkdirs()
        try {
            file.outputStream().use {
                if (!picture.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException()
            }
        } catch (e: IOException) {
            file.delete()
            throw e
        }
        loaded[name] = picture
        return name
    }

    /** Deletes the pictures that aren't in [used]. */
    fun keepOnly(used: Set<String>) {
        folder.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
        loaded.keys.retainAll(used)
    }

    companion object {
        /** The same as in the Linux app. */
        private const val SIZE = 256

        /** The middle of a picture, as an avatar. */
        @Throws(IOException::class)
        suspend fun read(resolver: ContentResolver, picture: Uri): Bitmap = withContext(Dispatchers.IO) {
            val square = try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, picture)) { decoder, info, _ ->
                    // Hardware bitmaps can't be saved.
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val shrink = (minOf(info.size.width, info.size.height) / SIZE).coerceAtLeast(1)
                    val width = info.size.width / shrink
                    val height = info.size.height / shrink
                    decoder.setTargetSize(width, height)
                    val side = minOf(width, height)
                    val left = (width - side) / 2
                    val top = (height - side) / 2
                    decoder.crop = Rect(left, top, left + side, top + side)
                }
            } catch (e: SecurityException) {
                throw IOException(e)
            }
            Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
        }
    }
}
