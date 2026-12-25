package io.github.jed_smallwood.plainrdp

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Shares the tablet's clipboard with one session, while it's in front: text
 * and pictures.
 *
 * The computer is only told what there is. It's read when somebody pastes it
 * there, so what's copied for other apps, passwords for one, stays on the
 * tablet. Android also shows a notice whenever an app reads the clipboard.
 */
class SessionClipboard(private val context: Context, private val onTooLarge: () -> Unit) {
    private val manager = context.getSystemService(ClipboardManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val changed = ClipboardManager.OnPrimaryClipChangedListener { offer() }

    /** Marks the clips that came from this session. */
    private val id = UUID.randomUUID().toString()

    // Main thread only, but for inFront and pasted.
    private var session: Session? = null
    @Volatile private var inFront = false

    /** When the clip that the computer knows of was copied. */
    private var offered: Long? = null
    private var waiting: Waiting? = null

    /** What the computer was last given. */
    @Volatile private var pasted: Pasted? = null

    /** A copy from the computer; [picture] is a file, or else it's [text]. */
    private class Waiting(val text: String, val picture: File?, val since: Long)

    private class Pasted(val clip: Long, val size: Int, val hash: Int)

    /** A session has connected, or null: it ended. */
    fun attach(session: Session?) {
        this.session = session
        offered = null
        waiting = null
        if (inFront) offer()
    }

    /** Android lets an app use the clipboard only while its window has the focus. */
    fun setInFront(now: Boolean) {
        if (now == inFront) return
        inFront = now
        if (now) {
            manager.addPrimaryClipChangedListener(changed)
            deliver()
            offer()
        } else {
            manager.removePrimaryClipChangedListener(changed)
        }
    }

    /** Tells the computer what the clipboard holds, unless it knows. */
    private fun offer() {
        val session = session ?: return
        val clip = manager.primaryClipDescription
        val copied = clip?.timestamp ?: 0
        if (copied == offered) return
        offered = copied
        // The computer's own copy: it still has it, perhaps with formatting.
        if (clip?.extras?.getString(SOURCE) == id) return
        session.offerClip(clip.hasText(), clip.hasPicture())
    }

    /** Someone pastes text on the computer. On the session's threads. */
    fun read(): String? {
        if (!inFront) return null
        return try {
            val clip = manager.primaryClip ?: return null
            val pictures = clip.description.hasPicture()
            (0 until clip.itemCount)
                .map { clip.getItemAt(it) }
                // A picture would be read as text, or give its address.
                .mapNotNull { if (pictures) it.text else it.coerceToText(context) }
                .joinToString("\n")
                .ifEmpty { null }
                ?.also { pasted = Pasted(clip.description.timestamp, it.length, it.hashCode()) }
        } catch (_: RuntimeException) {
            // Another app's content that can't be had, or too much of it.
            null
        }
    }

    /** Someone pastes a picture on the computer. On the session's threads. */
    fun readPicture(dib: Boolean): ByteArray? {
        if (!inFront) return null
        return try {
            val clip = manager.primaryClip ?: return null
            val uri = (0 until clip.itemCount).firstNotNullOfOrNull { clip.getItemAt(it).uri } ?: return null
            ClipboardPicture.load(context.contentResolver, uri, dib)
                .also { pasted = Pasted(clip.description.timestamp, it.size, it.contentHashCode()) }
        } catch (e: IOException) {
            failed("paste", e)
        } catch (e: RuntimeException) {
            failed("paste", e)
        } catch (e: OutOfMemoryError) {
            failed("paste", e)
        }
    }

    /** Someone copied text on the computer. */
    fun write(text: String) {
        if (isEcho(text.length, text.hashCode())) return
        receive(Waiting(text, null, System.currentTimeMillis()))
    }

    /** Someone copied a picture on the computer. On the session's threads. */
    fun writePicture(picture: ByteArray, dib: Boolean) {
        if (isEcho(picture.size, picture.contentHashCode())) return
        val since = System.currentTimeMillis()
        val file = File(folder(), "${UUID.randomUUID()}.png")
        try {
            file.parentFile?.mkdirs()
            ClipboardPicture.save(picture, dib, file)
        } catch (e: IOException) {
            file.delete()
            failed("copy", e)
            return
        } catch (e: OutOfMemoryError) {
            file.delete()
            failed("copy", e)
            return
        }
        main.post { receive(Waiting("", file, since)) }
    }

    /**
     * Some servers, such as xrdp, announce what they were just offered as a
     * copy of their own. It mustn't replace the original.
     */
    private fun isEcho(size: Int, hash: Int): Boolean {
        val last = pasted ?: return false
        return last.size == size && last.hash == hash &&
            last.clip == manager.primaryClipDescription?.timestamp
    }

    private fun receive(copy: Waiting) {
        waiting?.picture?.delete()
        waiting = copy
        if (inFront) deliver()
    }

    private fun deliver() {
        val copy = waiting ?: return
        waiting = null
        // Another session's copy may have cleared it away, below.
        if (copy.picture?.exists() == false) return
        // Something newer was copied on the tablet meanwhile.
        if ((manager.primaryClipDescription?.timestamp ?: 0) > copy.since) {
            copy.picture?.delete()
            return
        }
        try {
            val clip = if (copy.picture == null) {
                ClipData.newPlainText(LABEL, copy.text)
            } else {
                // Android lets whoever pastes it read the file.
                val uri = FileProvider.getUriForFile(context, context.packageName + AUTHORITY, copy.picture)
                ClipData.newUri(context.contentResolver, LABEL, uri)
            }
            clip.description.extras = PersistableBundle().apply { putString(SOURCE, id) }
            manager.setPrimaryClip(clip)
        } catch (_: RuntimeException) {
            // Android takes about a megabyte of text.
            copy.picture?.delete()
            onTooLarge()
            return
        }
        // Earlier pictures have just left the clipboard. A later one may be being saved.
        folder().listFiles()?.forEach {
            if (it != copy.picture && it.lastModified() < copy.since) it.delete()
        }
    }

    private fun folder() = File(context.cacheDir, "clipboard")

    /** Says why, but nothing about what was copied. */
    private fun failed(what: String, why: Throwable): Nothing? {
        Log.w("PlainRDP", "Couldn't $what a picture: ${why.javaClass.simpleName}")
        return null
    }

    private companion object {
        const val SOURCE = "io.github.jed_smallwood.plainrdp.session"
        const val LABEL = "PlainRDP"

        /** The same as in the manifest. */
        const val AUTHORITY = ".clipboard"
    }
}

private fun ClipDescription?.hasPicture() = this?.hasMimeType("image/*") == true

/** A picture's address isn't text to paste. */
private fun ClipDescription?.hasText() = when {
    this == null -> false
    hasPicture() -> hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN)
    else -> hasMimeType("text/*")
}

/** Windows ends lines with CR LF, Android with LF. */
fun toWindowsLines(text: String) = toAndroidLines(text).replace("\n", "\r\n")

fun toAndroidLines(text: String) = text.replace("\r\n", "\n")
