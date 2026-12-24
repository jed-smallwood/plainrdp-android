package io.github.jed_smallwood.plainrdp

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel

/** What the screen shows. Outlives the activity when it's recreated. */
class SessionModel(application: Application) : AndroidViewModel(application) {
    enum class Phase { Idle, Connecting, Connected }

    sealed interface Question {
        data class CheckCertificate(val certificate: Certificate) : Question
        data class AskSignIn(val username: String, val domain: String) : Question
    }

    var phase by mutableStateOf(Phase.Idle)
        private set
    var host by mutableStateOf("")
        private set
    var question by mutableStateOf<Question?>(null)
        private set
    var desktop by mutableStateOf<Bitmap?>(null)
        private set

    /** Why the last session ended, if that needs saying. */
    var ending by mutableStateOf<Ending?>(null)
        private set

    /** Called on the session's threads when the desktop's picture changes. */
    @Volatile var onFrame: (() -> Unit)? = null

    /** What the user does in the session. New for each one. */
    var input by mutableStateOf<RemoteInput?>(null)
        private set

    private var session: Session? = null

    init {
        Native.setHome(application.filesDir.path.encodeToByteArray())
    }

    fun connect(host: String, width: Int, height: Int, scale: Int) {
        if (phase != Phase.Idle) return
        this.host = host.trim()
        ending = null
        phase = Phase.Connecting
        session = Session(this.host, width, height, scale, listener).also {
            input = RemoteInput(it)
            it.start()
        }
    }

    fun disconnect() {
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
        session?.answerSignIn(answer)
    }

    override fun onCleared() {
        session?.stop()
    }

    private val listener = object : Session.Listener {
        override fun onDesktop(bitmap: Bitmap) {
            desktop = bitmap
        }

        override fun onFrame() {
            onFrame?.invoke()
        }

        override fun onConnected() {
            phase = Phase.Connected
        }

        override fun onCertificate(certificate: Certificate) {
            question = Question.CheckCertificate(certificate)
        }

        override fun onSignIn(username: String, domain: String) {
            question = Question.AskSignIn(username, domain)
        }

        override fun onEnded(error: String, info: String) {
            session = null
            input = null
            question = null
            desktop = null
            phase = Phase.Idle
            ending = classify(error, info)
        }
    }
}
