package io.github.jed_smallwood.plainrdp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** The app's own copy of the Overview's background picture, so it lasts if the original moves. */
class BackgroundFile(private val context: Context) {
    private val file = File(context.filesDir, "overview-background.jpg")

    suspend fun load(): Bitmap? = withContext(Dispatchers.IO) {
        try {
            if (file.exists()) ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) else null
        } catch (_: IOException) {
            null
        }
    }

    @Throws(IOException::class)
    suspend fun replace(picture: Uri): Bitmap = withContext(Dispatchers.IO) {
        val source = ImageDecoder.createSource(context.contentResolver, picture)
        val bitmap = try {
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                // Hardware bitmaps can't be saved.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val largest = maxOf(info.size.width, info.size.height)
                if (largest > MAX_SIZE) {
                    decoder.setTargetSize(
                        maxOf(info.size.width * MAX_SIZE / largest, 1),
                        maxOf(info.size.height * MAX_SIZE / largest, 1),
                    )
                }
            }
        } catch (e: SecurityException) {
            throw IOException(e)
        }
        val new = File(file.path + ".new")
        new.outputStream().use {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) throw IOException()
        }
        if (!new.renameTo(file)) throw IOException()
        bitmap
    }

    fun delete() {
        file.delete()
    }

    private companion object {
        const val MAX_SIZE = 2560
    }
}
