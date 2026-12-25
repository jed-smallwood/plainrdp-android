package io.github.jed_smallwood.plainrdp

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class Certificate(
    val host: String,
    val port: Int,
    val commonName: String,
    val issuer: String,
    val fingerprint: String,
    val changed: Boolean,
    val oldFingerprint: String,
    /** It was issued for another name than the one connected to. */
    val mismatch: Boolean,
)

enum class CertificateAnswer(val code: Int) { Refuse(0), Remember(1), Once(2) }

class SignIn(val username: String, val password: String, val domain: String)

/**
 * One RDP session on its own thread. [Listener] is called on the main thread,
 * except where it says otherwise.
 */
class Session(
    private val host: String,
    private val width: Int,
    private val height: Int,
    private val scale: Int,
    private val listener: Listener,
) : RemoteInput.Sink {
    interface Listener {
        fun onDesktop(bitmap: Bitmap)

        /** The bitmap's contents changed. Called on the session's threads. */
        fun onFrame()
        fun onConnected()
        fun onCertificate(certificate: Certificate)
        fun onSignIn(username: String, domain: String)

        /** Text was copied on the computer. */
        fun onCopied(text: String)

        /** A picture was. See [NativeEvents.onCopiedPicture]. Called on the session's threads. */
        fun onCopiedPicture(picture: ByteArray, dib: Boolean)

        /** The computer pastes the text it was offered. Called on the session's threads. */
        fun onPaste(): String?

        /** The computer pastes the picture it was offered. Called on the session's threads. */
        fun onPastePicture(dib: Boolean): ByteArray?

        /** FreeRDP's error name and the server's reason; either may be empty. */
        fun onEnded(error: String, info: String)
    }

    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var handle = 0L
    private val stopped = AtomicBoolean()

    // The question the session thread is waiting on, if any.
    @Volatile private var certificateAnswer: CompletableFuture<CertificateAnswer>? = null
    @Volatile private var signInAnswer: CompletableFuture<SignIn?>? = null

    fun start() {
        thread(name = "rdp-session") {
            val session = Native.create(arguments(host, width, height, scale), events)
            if (session == 0L) {
                main.post { listener.onEnded("BAD_ARGUMENTS", "") }
                return@thread
            }
            synchronized(lock) {
                handle = session
                if (stopped.get()) Native.stop(session)
            }
            val (error, info) = Native.run(session).map { it.decodeToString() }
            synchronized(lock) { handle = 0 }
            Native.free(session)
            main.post { listener.onEnded(error, info) }
        }
    }

    fun stop() {
        stopped.set(true)
        certificateAnswer?.complete(CertificateAnswer.Refuse)
        signInAnswer?.complete(null)
        synchronized(lock) { if (handle != 0L) Native.stop(handle) }
    }

    fun resize(width: Int, height: Int, scale: Int) {
        synchronized(lock) { if (handle != 0L) Native.resize(handle, width, height, scale) }
    }

    /** The tablet's clipboard changed: what it holds. */
    fun offerClip(hasText: Boolean, hasPicture: Boolean) {
        synchronized(lock) { if (handle != 0L) Native.offerClip(handle, hasText, hasPicture) }
    }

    override fun key(down: Boolean, repeat: Boolean, evdev: Int) {
        synchronized(lock) { if (handle != 0L) Native.key(handle, down, repeat, evdev) }
    }

    override fun text(text: String) {
        synchronized(lock) { if (handle != 0L) Native.text(handle, text.toCharArray()) }
    }

    /** Whether the computer can be sent every character of [text]. Only once connected. */
    fun canType(text: String): Boolean =
        synchronized(lock) { handle != 0L && Native.canType(handle, text.toCharArray()) }

    override fun mouse(ext: Boolean, flags: Int, x: Int, y: Int) {
        synchronized(lock) { if (handle != 0L) Native.mouse(handle, ext, flags, x, y) }
    }

    override fun locks(flags: Int) {
        synchronized(lock) { if (handle != 0L) Native.locks(handle, flags) }
    }

    fun answerCertificate(answer: CertificateAnswer) {
        certificateAnswer?.complete(answer)
    }

    /** Null cancels. */
    fun answerSignIn(answer: SignIn?) {
        signInAnswer?.complete(answer)
    }

    private val events = object : NativeEvents {
        override fun onSurface(width: Int, height: Int): Bitmap {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            // FreeRDP doesn't fill in the fourth byte.
            bitmap.setHasAlpha(false)
            main.post { listener.onDesktop(bitmap) }
            return bitmap
        }

        override fun onFrame() = listener.onFrame()

        override fun onConnected() {
            main.post { listener.onConnected() }
        }

        override fun onCopied(text: CharArray) {
            val lines = toAndroidLines(text.concatToString())
            main.post { listener.onCopied(lines) }
        }

        override fun onCopiedPicture(picture: ByteArray, dib: Boolean) =
            listener.onCopiedPicture(picture, dib)

        override fun onPaste() = listener.onPaste()?.let(::toWindowsLines)

        override fun onPastePicture(dib: Boolean) = listener.onPastePicture(dib)

        override fun onCertificate(
            host: ByteArray, port: Int, commonName: ByteArray, issuer: ByteArray,
            fingerprint: ByteArray, changed: Boolean, oldFingerprint: ByteArray, flags: Int,
        ): Int {
            val certificate = Certificate(
                host.decodeToString(), port, commonName.decodeToString(), issuer.decodeToString(),
                fingerprint.decodeToString(), changed, oldFingerprint.decodeToString(),
                mismatch = flags and VERIFY_CERT_FLAG_MISMATCH != 0,
            )
            val answer = CompletableFuture<CertificateAnswer>()
            certificateAnswer = answer
            // stop() sets the flag first, so one of the two sees the other.
            if (stopped.get()) return CertificateAnswer.Refuse.code
            main.post { listener.onCertificate(certificate) }
            return answer.get().code.also { certificateAnswer = null }
        }

        override fun onSignIn(username: ByteArray, domain: ByteArray): Array<ByteArray>? {
            val answer = CompletableFuture<SignIn?>()
            signInAnswer = answer
            if (stopped.get()) return null
            main.post { listener.onSignIn(username.decodeToString(), domain.decodeToString()) }
            val signIn = answer.get().also { signInAnswer = null } ?: return null
            return arrayOf(
                signIn.username.encodeToByteArray(),
                signIn.password.encodeToByteArray(),
                signIn.domain.encodeToByteArray(),
            )
        }
    }

    private companion object {
        const val VERIFY_CERT_FLAG_MISMATCH = 0x80
    }
}

/** FreeRDP's command-line arguments for a connection. */
fun arguments(host: String, width: Int, height: Int, scale: Int): Array<ByteArray> = listOf(
    "/v:$host",
    // Widths must be even.
    "/size:${width.coerceAtLeast(200) and 1.inv()}x${height.coerceAtLeast(200)}",
    "/scale-desktop:$scale",
    "/scale-device:${if (scale > 100) 180 else 100}",
    "+dynamic-resolution",
    "/bpp:32",
    "/network:auto",
    // GNOME Remote Desktop refuses clients that don't offer the graphics pipeline.
    "/gfx",
    "+clipboard",
    "/audio-mode:none",
).map { it.encodeToByteArray() }.toTypedArray()
