package io.github.jed_smallwood.plainrdp

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.roundToInt

/** A session's desktop, full screen. */
@Composable
fun SessionScreen(
    session: OpenSession,
    scale: Int,
    onBack: () -> Unit,
    onDesktopLogin: () -> Unit,
) {
    var typing by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    // Kept here, so the menu is still there after the keyboard took its place.
    val menuOffset = rememberSaveable { mutableFloatStateOf(0f) }
    val context = LocalContext.current
    val desktop = remember { DesktopView(context) }
    BackHandler {
        when {
            typing -> typing = false
            menu -> menu = false
            else -> onBack()
        }
    }
    HideSystemBars()

    LaunchedEffect(typing) { if (typing) desktop.showKeyboard() }
    val keyboardShown = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { session.clipboard.setInFront(focused) }
    DisposableEffect(Unit) { onDispose { session.clipboard.setInFront(false) } }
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
                    onTouch = { menu = false }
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
                it.input = session.input.takeUnless { session.reconnecting }
                it.pointer = session.pointer
            },
        )
        if (session.reconnecting) Reconnecting()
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
            SessionMenu(
                Modifier.align(Alignment.CenterEnd),
                menuOffset,
                open = menu,
                onOpen = { menu = it },
                onOverview = onBack,
                onKeyboard = { menu = false; typing = true },
                onDesktopLogin = { menu = false; onDesktopLogin() },
            )
        }
    }
}

/** Over the desktop as it was when the connection dropped. */
@Composable
private fun Reconnecting() {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Row(
                Modifier.padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                Text(stringResource(R.string.reconnecting))
            }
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

/**
 * A button at the edge that opens a menu. It slides along the edge, to get
 * out of the way.
 *
 * The desktop keeps the keyboard throughout. So the menu isn't a popup, which
 * is a window of its own, and nothing in it takes the focus.
 */
@Composable
private fun SessionMenu(
    modifier: Modifier,
    position: MutableFloatState,
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    onOverview: () -> Unit,
    onKeyboard: () -> Unit,
    onDesktopLogin: () -> Unit,
) {
    var offset by position
    var height by remember { mutableIntStateOf(0) }
    // Half the window, less half of this: it starts in the middle.
    val limit = ((LocalWindowInfo.current.containerSize.height - height) / 2f).coerceAtLeast(0f)
    val slide = rememberDraggableState { delta -> offset = (offset + delta).coerceIn(-limit, limit) }
    Row(
        modifier
            .offset { IntOffset(0, offset.coerceIn(-limit, limit).roundToInt()) }
            .onSizeChanged { height = it.height }
            .draggable(slide, Orientation.Vertical),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(
            open,
            enter = fadeIn() + expandHorizontally(expandFrom = Alignment.End),
            exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                shadowElevation = 4.dp,
            ) {
                Row(Modifier.padding(4.dp)) {
                    MenuItem(R.drawable.ic_overview, R.string.overview, onOverview)
                    MenuItem(R.drawable.ic_keyboard, R.string.keyboard, onKeyboard)
                    MenuItem(R.drawable.ic_login, R.string.desktop_login, onDesktopLogin)
                }
            }
        }
        FilledTonalIconButton(
            onClick = { onOpen(!open) },
            modifier = Modifier.focusProperties { canFocus = false }.alpha(if (open) 1f else 0.85f),
        ) {
            Icon(
                painterResource(if (open) R.drawable.ic_close else R.drawable.ic_menu),
                stringResource(if (open) R.string.hide_menu else R.string.show_menu),
            )
        }
    }
}

@Composable
private fun MenuItem(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) {
    Column(
        Modifier
            .focusProperties { canFocus = false }
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .widthIn(min = 80.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(painterResource(icon), null)
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}
