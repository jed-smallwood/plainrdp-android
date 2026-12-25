package io.github.jed_smallwood.plainrdp

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.roundToInt

/** A session's desktop, full screen. */
@Composable
fun SessionScreen(session: OpenSession, scale: Int, onBack: () -> Unit) {
    var typing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val desktop = remember { DesktopView(context) }
    BackHandler { if (typing) typing = false else onBack() }
    HideSystemBars()

    LaunchedEffect(typing) { if (typing) desktop.showKeyboard() }
    val keyboardShown = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val focused = LocalWindowInfo.current.isWindowFocused
    var wasShown by remember { mutableStateOf(false) }
    LaunchedEffect(keyboardShown, typing, focused) {
        // It may still be up from signing in.
        if (keyboardShown && !typing && focused) desktop.hideKeyboard()
        // The user can also put it away with its own button.
        if (wasShown && !keyboardShown) typing = false
        wasShown = keyboardShown
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = {
                desktop.apply {
                    onResize = { width, height -> session.resize(width, height, scale) }
                    session.onFrame = { postInvalidateOnAnimation() }
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = {
                session.onFrame = null
                it.input?.releaseAll()
            },
            update = {
                it.desktop = session.desktop
                it.input = session.input
            },
        )
        val input = session.input
        if (typing && input != null) {
            DisposableEffect(Unit) { onDispose { desktop.setCover(0) } }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { desktop.setCover(it.height) }
                    .imePadding(),
            ) {
                KeyBar(input, onHide = { typing = false })
            }
        } else {
            SessionButtons(
                Modifier.align(Alignment.CenterEnd),
                onOverview = onBack,
                onKeyboard = { typing = true },
            )
        }
    }
}

@Composable
private fun HideSystemBars() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        // Swiping them in shows them on a dark shade, where dark icons are lost.
        val lightStatus = controller.isAppearanceLightStatusBars
        val lightNavigation = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller.isAppearanceLightStatusBars = lightStatus
            controller.isAppearanceLightNavigationBars = lightNavigation
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/** They slide along the edge, to get out of the way. */
@Composable
private fun SessionButtons(modifier: Modifier, onOverview: () -> Unit, onKeyboard: () -> Unit) {
    var offset by rememberSaveable { mutableFloatStateOf(0f) }
    val height = LocalWindowInfo.current.containerSize.height
    val slide = rememberDraggableState { delta ->
        offset = (offset + delta).coerceIn(-height * 0.45f, height * 0.45f)
    }
    Column(
        modifier
            .offset { IntOffset(0, offset.roundToInt()) }
            .draggable(slide, Orientation.Vertical)
            .alpha(0.85f),
    ) {
        FilledTonalIconButton(onClick = onOverview) {
            Icon(painterResource(R.drawable.ic_overview), stringResource(R.string.show_overview))
        }
        FilledTonalIconButton(onClick = onKeyboard) {
            Icon(painterResource(R.drawable.ic_keyboard), stringResource(R.string.show_keyboard))
        }
    }
}
