package io.github.jed_smallwood.plainrdp

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A session in the Overview, from connecting until it's closed. Main thread only. */
class OpenSession(connection: Connection, private val owner: Owner) {
    enum class Phase { Connecting, Connected, Ended }

    sealed interface Question {
        data class CheckCertificate(val certificate: Certificate) : Question
        data class AskSignIn(val username: String, val domain: String) : Question
    }

    interface Owner {
        fun onConnected(session: OpenSession)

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

    /** Null once it has ended. */
    var input by mutableStateOf<RemoteInput?>(null)
        private set

    /** What the user signed in as, if they were asked. */
    var signedInAs = ""
        private set

    /** Called on the session's threads when the desktop's picture changes. */
    @Volatile var onFrame: (() -> Unit)? = null

    /** Whether the picture changed since the Overview last drew it. */
    @Volatile var changed = false

    private var session: Session? = null

    fun start(width: Int, height: Int, scale: Int) {
        phase = Phase.Connecting
        ending = null
        val session = Session(connection.host, width, height, scale, listener)
        this.session = session
        input = RemoteInput(session)
        session.start()
    }

    fun stop() {
        question = null
        session?.stop()
    }

    fun resize(width: Int, height: Int, scale: Int) {
        session?.resize(width, height, scale)
    }

    fun answerCertificate(answer: CertificateAnswer) {
        question = null
        session?.answerCertificate(answer)
    }

    fun answerSignIn(answer: SignIn?) {
        question = null
        if (answer != null) signedInAs = answer.username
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
            owner.onConnected(this@OpenSession)
        }

        override fun onCertificate(certificate: Certificate) {
            question = Question.CheckCertificate(certificate)
        }

        override fun onSignIn(username: String, domain: String) {
            question = Question.AskSignIn(
                username.ifEmpty { signedInAs.ifEmpty { connection.username } }, domain,
            )
        }

        override fun onEnded(error: String, info: String) {
            ending = classify(error, info, connected = phase == Phase.Connected)
            session = null
            input = null
            question = null
            desktop = null
            phase = Phase.Ended
            owner.onEnded(this@OpenSession)
        }
    }
}
