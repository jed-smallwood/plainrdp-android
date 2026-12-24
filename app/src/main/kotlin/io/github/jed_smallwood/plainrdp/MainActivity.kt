package io.github.jed_smallwood.plainrdp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {
    private val model by viewModels<SessionModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // As large as Android draws its own interface, within what RDP allows.
        val scale = (resources.displayMetrics.density * 100).toInt().coerceIn(100, 500)
        setContent {
            PlainRdpTheme {
                if (model.phase == SessionModel.Phase.Connected) {
                    SessionScreen(model, scale)
                } else {
                    ConnectScreen(model) { host ->
                        val window = windowManager.currentWindowMetrics.bounds
                        model.connect(host, window.width(), window.height(), scale)
                    }
                }
                when (val question = model.question) {
                    is SessionModel.Question.CheckCertificate ->
                        CertificateDialog(question.certificate, model::answerCertificate)
                    is SessionModel.Question.AskSignIn ->
                        SignInDialog(model.host, question.username, question.domain, model::answerSignIn)
                    null -> {}
                }
            }
        }
    }
}
