package io.github.jed_smallwood.plainrdp

import android.graphics.Bitmap
import androidx.annotation.Keep

/** The C side, in native/jni.c. Text is UTF-8 bytes, but for the clipboard's. */
@Keep
object Native {
    init {
        System.loadLibrary("plainrdp")
    }

    /** Where FreeRDP keeps the certificates it's told to remember. */
    @JvmStatic external fun setHome(dir: ByteArray)

    /** Takes FreeRDP arguments, and whether to offer H.264. Returns 0 if they're invalid. */
    @JvmStatic external fun create(args: Array<ByteArray>, video: Boolean, events: NativeEvents): Long

    /** Connects and blocks until the session ends: FreeRDP's error, and the server's reason. */
    @JvmStatic external fun run(session: Long): Array<ByteArray>

    @JvmStatic external fun stop(session: Long)
    @JvmStatic external fun resize(session: Long, width: Int, height: Int, scale: Int)

    /** [evdev] is a Linux key code, as in KeyEvent.getScanCode(). */
    @JvmStatic external fun key(session: Long, down: Boolean, repeat: Boolean, evdev: Int)
    @JvmStatic external fun text(session: Long, text: CharArray)

    /** Whether [text] would type all of it. Only once connected. */
    @JvmStatic external fun canType(session: Long, text: CharArray): Boolean

    /** [ext] is for the extra buttons, which have flags of their own. */
    @JvmStatic external fun mouse(session: Long, ext: Boolean, flags: Int, x: Int, y: Int)
    @JvmStatic external fun locks(session: Long, flags: Int)

    /** The tablet's clipboard changed: what it holds. */
    @JvmStatic external fun offerClip(session: Long, hasText: Boolean, hasPicture: Boolean)

    /** Only once [run] has returned. */
    @JvmStatic external fun free(session: Long)
}

/** Called from the session's threads, never the main one. */
@Keep
interface NativeEvents {
    /** The desktop has a new size: returns the bitmap to draw it into. */
    fun onSurface(width: Int, height: Int): Bitmap?
    fun onFrame()

    /** Also after each reconnect. */
    fun onConnected()

    /**
     * The connection dropped ([first]), or connecting again failed. Blocks
     * until it's time to try, and returns true; or returns false to give up.
     */
    fun onRetry(first: Boolean): Boolean

    /**
     * The mouse pointer changed: its colours, and the spot in it that points.
     * Null is the usual arrow, and a [width] of 0 hides it.
     */
    fun onPointer(pixels: IntArray?, width: Int, height: Int, x: Int, y: Int)

    /** Returns 1 to accept and remember, 2 to accept once, 0 to refuse. */
    fun onCertificate(
        host: ByteArray, port: Int, commonName: ByteArray, issuer: ByteArray,
        fingerprint: ByteArray, changed: Boolean, oldFingerprint: ByteArray, flags: Int,
    ): Int

    /** Returns user name, password and domain, or null to cancel. */
    fun onSignIn(username: ByteArray, domain: ByteArray): Array<ByteArray>?

    /** Text was copied on the computer. */
    fun onCopied(text: CharArray)

    /** A picture was: a Windows bitmap without its file header if [dib], or else a PNG. */
    fun onCopiedPicture(picture: ByteArray, dib: Boolean)

    /** The computer pastes the text it was offered. */
    fun onPaste(): String?

    /** The computer pastes the picture it was offered, in one of the same two kinds. */
    fun onPastePicture(dib: Boolean): ByteArray?
}
