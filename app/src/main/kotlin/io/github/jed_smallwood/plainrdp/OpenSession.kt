package io.github.jed_smallwood.plainrdp

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/** A session in the Overview, from connecting until it's closed. Main thread only. */
class OpenSession(
    connection: Connection,
    private val owner: Owner,
    val clipboard: SessionClipboard,
) {
    enum class Phase { Connecting, Connected, Ended }

    sealed interface Question {
        data class CheckCertificate(val certificate: Certificate) : Question
        data class AskSignIn(val username: String, val domain: String) : Question
    }

    interface Owner {
        fun onConnected(session: OpenSession)

        /** Answers with the connection's saved password, or null. On the main thread. */
        fun findPassword(connection: Connection, onFound: (String?) -> Unit)

        /** [OpenSession.ending] says why, if that needs saying. */
        fun onEnded(session: OpenSession)
    }

    var connection by mutableStateOf(connection)
    var phase by mutableStateOf(Phase.Connecting)
        private set
    var question by mutableStateOf<Question?>(null)
        private set
    var desktop by mutableStateOf<Bitmap?>(null)
        private set
    var ending by mutableStateOf<Ending?>(null)
        private set

    /** The connection dropped, and it's trying to connect again. */
    var reconnecting by mutableStateOf(false)
        private set
    var pointer by mutableStateOf<PointerShape?>(null)
        private set

    /** Null once it has ended. */
    var input by mutableStateOf<RemoteInput?>(null)
        private set

    /** What the user signed in as, if they were asked. */
    var signedInAs = ""
        private set

    /** The password to save once it has proved right, if the user wants that. */
    var passwordToSave: String? = null
        private set

    /** The saved password was refused, so ask instead of trying it again. */
    private var savedPasswordFailed = false
    private var usedSavedPassword = false

    /** Called on the session's threads when the desktop's picture changes. */
    @Volatile var onFrame: (() -> Unit)? = null

    /** Whether the picture changed since the Overview last drew it. */
    @Volatile var changed = false

    private var session: Session? = null
    private var typingLogin = false

    /** [visible] says whether the user can see the app. */
    fun start(width: Int, height: Int, scale: Int, visible: Boolean = true) {
        phase = Phase.Connecting
        ending = null
        passwordToSave = null
        usedSavedPassword = false
        val session = Session(connection.host, width, height, scale, listener)
        this.session = session
        input = RemoteInput(session)
        session.setVisible(visible)
        session.start()
    }

    /** The saved password was changed. */
    fun passwordChanged() {
        savedPasswordFailed = false
    }

    fun stop() {
        question = null
        session?.stop()
    }

    fun setVisible(visible: Boolean) {
        session?.setVisible(visible)
    }

    fun resize(width: Int, height: Int, scale: Int) {
        session?.resize(width, height, scale)
    }

    /**
     * Types a login into a login screen inside the desktop. An empty
     * [username] types only the password. Returns false, with nothing typed,
     * if the computer can't be sent some of the characters: part of a
     * password would only cost a failed login.
     */
    suspend fun typeLogin(username: String, password: String): Boolean {
        val session = session ?: return true
        val input = input ?: return true
        // Twice at once would mix the two up.
        if (phase != Phase.Connected || reconnecting || typingLogin) return true
        if (!session.canType(username + password)) return false
        typingLogin = true
        try {
            input.releaseAll()
            if (username.isNotEmpty()) {
                input.type(username + "\n")
                // GNOME asks for the password on a second screen.
                delay(PASSWORD_SCREEN_MS)
                // It may have ended meanwhile, or even been started again.
                if (this.session !== session || reconnecting) return true
                input.releaseAll()
            }
            input.type(password + "\n")
        } finally {
            typingLogin = false
        }
        return true
    }

    fun answerCertificate(answer: CertificateAnswer) {
        question = null
        session?.answerCertificate(answer)
    }

    fun answerSignIn(answer: SignIn?, save: Boolean) {
        question = null
        if (answer != null) signedInAs = answer.username
        passwordToSave = answer?.password.takeIf { save }
        session?.answerSignIn(answer)
    }

    private val listener = object : Session.Listener {
        override fun onDesktop(bitmap: Bitmap) {
            desktop = bitmap
        }

        override fun onFrame() {
            changed = true
            onFrame?.invoke()
        }

        override fun onConnected() {
            phase = Phase.Connected
            savedPasswordFailed = false
            clipboard.attach(session)
            owner.onConnected(this@OpenSession)
        }

        override fun onDropped() {
            reconnecting = true
            // The session forgets what's held down, so this must too.
            input?.releaseAll()
        }

        override fun onReconnected() {
            input?.releaseAll()
            reconnecting = false
        }

        override fun onPointer(shape: PointerShape?) {
            pointer = shape
        }

        override fun onCertificate(certificate: Certificate) {
            question = Question.CheckCertificate(certificate)
        }

        override fun onSignIn(username: String, domain: String) {
            val name = username.ifEmpty { signedInAs.ifEmpty { connection.username } }
            val ask = { question = Question.AskSignIn(name, domain) }
            // Asked again in the same attempt means that it was wrong.
            if (name.isEmpty() || savedPasswordFailed || usedSavedPassword) return ask()
            val asking = session
            owner.findPassword(connection) { password ->
                when {
                    // It ended or was closed meanwhile.
                    asking == null || session !== asking -> {}
                    password == null -> ask()
                    else -> {
                        usedSavedPassword = true
                        asking.answerSignIn(SignIn(name, password, domain))
                    }
                }
            }
        }

        override fun onCopied(text: String) = clipboard.write(text)

        override fun onCopiedPicture(picture: ByteArray, dib: Boolean) =
            clipboard.writePicture(picture, dib)

        override fun onPaste() = clipboard.read()

        override fun onPastePicture(dib: Boolean) = clipboard.readPicture(dib)

        override fun onEnded(error: String, info: String) {
            ending = classify(error, info, connected = phase == Phase.Connected)
            // Only the account's own errors: a computer that's off says nothing about it.
            if (usedSavedPassword && ending?.title == R.string.sign_in_failed) savedPasswordFailed = true
            passwordToSave = null
            clipboard.attach(null)
            session = null
            input = null
            question = null
            desktop = null
            pointer = null
            reconnecting = false
            phase = Phase.Ended
            owner.onEnded(this@OpenSession)
        }
    }

    private companion object {
        const val PASSWORD_SCREEN_MS = 1500L
    }
}
