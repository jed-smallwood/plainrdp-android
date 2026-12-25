package io.github.jed_smallwood.plainrdp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key

class MainActivity : ComponentActivity() {
    private val model by viewModels<AppModel>()

    /** As large as Android draws its own interface, within what RDP allows. */
    private val scale get() = (resources.displayMetrics.density * 100).toInt().coerceIn(100, 500)

    private fun screen(): AppModel.Screen {
        val window = windowManager.currentWindowMetrics.bounds
        return AppModel.Screen(window.width(), window.height(), scale)
    }

    override fun onStart() {
        super.onStart()
        model.setVisible(true)
    }

    override fun onStop() {
        super.onStop()
        model.setVisible(false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model.reopen(screen())
        setContent {
            PlainRdpTheme {
                val showing = model.showing
                if (showing != null) {
                    key(showing) {
                        SessionScreen(
                            showing,
                            scale,
                            onBack = model::showOverview,
                            onDesktopLogin = { model.typeDesktopLogin(showing) },
                        )
                    }
                } else {
                    CompositionLocalProvider(LocalAvatarFiles provides model.avatars) {
                        Overview(model, ::screen)
                    }
                }
                model.sessions.find { it.question != null }?.let {
                    Question(it, canSave = model.isSaved(it.connection))
                }
            }
        }
    }
}
