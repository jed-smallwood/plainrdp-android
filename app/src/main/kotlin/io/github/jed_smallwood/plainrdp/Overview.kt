package io.github.jed_smallwood.plainrdp

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val PICTURE_MS = 250L
private val TileShape = RoundedCornerShape(12.dp)

/** The connections, and every open session's picture. */
@Composable
fun Overview(model: AppModel, screen: () -> AppModel.Screen) {
    // Takes the focus itself, or Quick Connect would get it and open the
    // keyboard on the way back from a session.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(Modifier.fillMaxSize().focusRequester(focus).focusable()) {
        BoxWithConstraints {
            if (maxWidth >= 600.dp) {
                Row {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                        Sidebar(
                            model, screen,
                            Modifier.fillMaxHeight().safeDrawingPadding(),
                            canCollapse = true,
                        )
                    }
                    Sessions(model, screen, Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.safeDrawingPadding()) {
                    Sidebar(model, screen, Modifier.weight(1f).fillMaxWidth())
                    if (model.sessions.isNotEmpty()) {
                        Sessions(model, screen, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun Sessions(model: AppModel, screen: () -> AppModel.Screen, modifier: Modifier) {
    var closing by remember { mutableStateOf<OpenSession?>(null) }
    var saving by remember { mutableStateOf<Connection?>(null) }

    Box(modifier) {
        model.background?.let {
            Image(
                it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            )
            // Keeps the logo and text readable on any picture.
            Box(
                Modifier.fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)),
            )
        }
        // Behind the sessions, so it never covers one.
        Image(
            painterResource(R.drawable.logo),
            stringResource(R.string.app_name),
            Modifier.align(Alignment.BottomEnd).systemBarsPadding().padding(end = 76.dp, bottom = 20.dp),
        )
        if (model.sessions.isEmpty()) {
            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(R.string.no_sessions),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    stringResource(R.string.no_sessions_message),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        LazyVerticalGrid(
            GridCells.Adaptive(280.dp),
            Modifier.fillMaxSize().safeDrawingPadding(),
            // Room to scroll the last ones clear of the logo.
            contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 80.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            items(model.sessions, key = { it.connection.id }) { session ->
                SessionTile(
                    session,
                    opacity = if (model.background == null) 1f else model.tileOpacity / 100f,
                    onOpen = { model.open(session.connection, screen()) },
                    onSave = { saving = session.connection }.takeIf { !model.isSaved(session.connection) },
                    onClose = {
                        if (session.phase == OpenSession.Phase.Connected) closing = session
                        else model.close(session)
                    },
                )
            }
        }
        BackgroundButton(
            model, Modifier.align(Alignment.BottomEnd).systemBarsPadding().padding(16.dp),
        )
    }

    closing?.let { session ->
        ConfirmDialog(
            title = stringResource(R.string.disconnect_title, session.connection.title),
            message = stringResource(R.string.disconnect_message),
            confirm = stringResource(R.string.disconnect),
            onConfirm = { model.close(session) },
            onDismiss = { closing = null },
        )
    }
    saving?.let { connection ->
        ConnectionEditor(
            connection,
            saved = false,
            hasPassword = false,
            hasDesktopPassword = false,
            onSave = { it, password, desktop, picture ->
                model.save(it, password, desktop, picture)
                saving = null
            },
            readAvatar = model::readAvatar,
            onDismiss = { saving = null },
        )
    }
}

@Composable
private fun SessionTile(
    session: OpenSession,
    opacity: Float,
    onOpen: () -> Unit,
    onSave: (() -> Unit)?,
    onClose: () -> Unit,
) {
    val connection = session.connection
    val connected = session.phase == OpenSession.Phase.Connected
    val desktop = session.desktop
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shape = if (desktop == null) 1.6f else desktop.width.toFloat() / desktop.height
        Surface(
            Modifier
                .fillMaxWidth()
                .aspectRatio(shape.coerceIn(1f, 2.4f))
                .clip(TileShape)
                .clickable(
                    enabled = connected,
                    onClickLabel = stringResource(R.string.show_session),
                    onClick = onOpen,
                ),
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            // Only this lets the background through. Notices and the name stay
            // easy to read.
            Box(
                Modifier
                    .fillMaxSize()
                    .alpha(opacity)
                    .border(3.dp, connection.color.color, TileShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                if (connected && !session.reconnecting) SessionPicture(session)
            }
            when {
                session.reconnecting -> Notice(
                    stringResource(R.string.reconnecting), null,
                ) { CircularProgressIndicator(Modifier.padding(bottom = 8.dp)) }
                connected -> {}
                session.phase == OpenSession.Phase.Connecting -> Notice(
                    stringResource(R.string.connecting), null,
                ) { CircularProgressIndicator(Modifier.padding(bottom = 8.dp)) }
                else -> session.ending?.let { ending ->
                    Notice(
                        stringResource(ending.title),
                        stringResource(ending.message, connection.host),
                        action = {
                            Button(onClick = onOpen) { Text(stringResource(R.string.reconnect)) }
                        },
                    )
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 10.dp).heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(connection, 28.dp)
                Text(
                    connection.title,
                    Modifier.weight(1f),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (onSave != null) {
                    TextButton(onClick = onSave) { Text(stringResource(R.string.save)) }
                }
                IconButton(onClick = onClose) {
                    val label = if (connected) R.string.disconnect_from else R.string.close_named
                    Icon(painterResource(R.drawable.ic_close), stringResource(label, connection.title))
                }
            }
        }
    }
}

@Composable
private fun Notice(
    title: String,
    message: String?,
    action: @Composable () -> Unit = {},
    above: @Composable () -> Unit = {},
) {
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        above()
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (message != null) {
            Text(
                message,
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
        action()
    }
}

/** The desktop, small, brought up to date a few times a second. */
@Composable
private fun SessionPicture(session: OpenSession) {
    val desktop = session.desktop ?: return
    val image = remember(desktop) { desktop.asImageBitmap() }
    var drawn by remember { mutableIntStateOf(0) }
    LaunchedEffect(session) {
        while (true) {
            delay(PICTURE_MS)
            if (session.changed) {
                session.changed = false
                drawn++
            }
        }
    }
    DisposableEffect(desktop) {
        // Smoother when drawn this small; not worth its cost at full size.
        desktop.setHasMipMap(true)
        onDispose { desktop.setHasMipMap(false) }
    }
    Canvas(Modifier.fillMaxSize().background(Color.Black)) {
        // Read here, so a change draws again.
        drawn.let {}
        drawImage(
            image,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
    }
}

@Composable
private fun BackgroundButton(model: AppModel, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { picture ->
        if (picture != null) model.chooseBackground(picture)
    }
    val choose = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    Box(modifier) {
        FilledTonalIconButton(onClick = { if (model.background == null) choose() else menu = true }) {
            Icon(painterResource(R.drawable.ic_image), stringResource(R.string.background_picture))
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.choose_background)) },
                onClick = { menu = false; choose() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.remove_background)) },
                onClick = { menu = false; model.removeBackground() },
            )
            HorizontalDivider()
            Text(
                stringResource(R.string.tile_opacity),
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            for (percent in AppModel.TILE_OPACITIES) {
                val chosen = percent == model.tileOpacity
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.percent, percent)) },
                    onClick = { menu = false; model.chooseTileOpacity(percent) },
                    modifier = Modifier.semantics { selected = chosen },
                    trailingIcon = if (!chosen) null else {
                        { Icon(painterResource(R.drawable.ic_check), null) }
                    },
                )
            }
        }
    }
}
