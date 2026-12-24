package io.github.jed_smallwood.plainrdp

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** The remote desktop, full screen. Back asks before disconnecting. */
@Composable
fun SessionScreen(model: SessionModel, scale: Int) {
    var leaving by remember { mutableStateOf(false) }
    BackHandler { leaving = true }
    HideSystemBars()

    AndroidView(
        factory = { context ->
            DesktopView(context).apply {
                onResize = { width, height -> model.resize(width, height, scale) }
                model.onFrame = { postInvalidateOnAnimation() }
            }
        },
        modifier = Modifier.fillMaxSize(),
        onRelease = { model.onFrame = null },
        update = { it.desktop = model.desktop },
    )

    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.disconnect_title, model.host)) },
            text = { Text(stringResource(R.string.disconnect_message)) },
            confirmButton = {
                TextButton(onClick = { leaving = false; model.disconnect() }) {
                    Text(stringResource(R.string.disconnect))
                }
            },
            dismissButton = {
                TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.stay)) }
            },
        )
    }
}

@Composable
private fun HideSystemBars() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
