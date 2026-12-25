package io.github.jed_smallwood.plainrdp

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val Connected = Color(0xFF26A269)

/** Quick Connect and the saved connections, or only avatars once collapsed. */
@Composable
fun Sidebar(
    model: AppModel,
    screen: () -> AppModel.Screen,
    modifier: Modifier = Modifier,
    canCollapse: Boolean = false,
) {
    val compact = canCollapse && model.compact
    val width by animateDpAsState(if (compact) 76.dp else 300.dp, label = "sidebar")
    /** The one being added or changed. */
    var editing by remember { mutableStateOf<Connection?>(null) }
    var removing by remember { mutableStateOf<Connection?>(null) }

    Column(if (canCollapse) modifier.width(width) else modifier) {
        if (!compact) QuickConnect { model.quickConnect(it, screen()) }
        Row(
            Modifier.fillMaxWidth().padding(start = if (compact) 0.dp else 16.dp, end = if (compact) 0.dp else 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!compact) {
                Text(
                    stringResource(R.string.connections),
                    Modifier.weight(1f).semantics { heading() },
                    maxLines = 1,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { editing = Connection("") }) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_connection))
            }
        }
        if (model.connections.isEmpty() && !compact) {
            Text(
                stringResource(R.string.no_connections),
                Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
            items(model.connections, key = { it.id }) { connection ->
                val session = model.sessions.find { it.connection.id == connection.id }
                ConnectionRow(
                    connection,
                    connected = session?.phase == OpenSession.Phase.Connected,
                    compact = compact,
                    onOpen = { model.open(connection, screen()) },
                    onEdit = { editing = connection },
                    onRemove = { removing = connection },
                )
            }
        }
        if (canCollapse) {
            IconButton(
                onClick = model::toggleCompact,
                modifier = Modifier
                    .align(if (compact) Alignment.CenterHorizontally else Alignment.Start)
                    .padding(4.dp),
            ) {
                Icon(
                    painterResource(if (compact) R.drawable.ic_expand else R.drawable.ic_collapse),
                    stringResource(if (compact) R.string.show_sidebar else R.string.show_only_avatars),
                )
            }
        }
    }

    editing?.let { connection ->
        ConnectionEditor(
            connection,
            saved = model.isSaved(connection),
            hasPassword = connection.id in model.withPassword,
            hasDesktopPassword = PasswordStore.desktopLoginId(connection.id) in model.withPassword,
            onSave = { it, password, desktop, picture ->
                model.save(it, password, desktop, picture)
                editing = null
            },
            readAvatar = model::readAvatar,
            onDismiss = { editing = null },
        )
    }
    removing?.let { connection ->
        ConfirmDialog(
            title = stringResource(R.string.remove_title, connection.title),
            message = stringResource(R.string.remove_message),
            confirm = stringResource(R.string.remove),
            onConfirm = { model.remove(connection) },
            onDismiss = { removing = null },
        )
    }
}

@Composable
private fun QuickConnect(onConnect: (String) -> Unit) {
    var host by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    TextField(
        value = host,
        onValueChange = { host = it },
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        placeholder = { Text(stringResource(R.string.quick_connect)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_computer), null) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Go,
        ),
        keyboardActions = KeyboardActions(
            onGo = {
                if (host.isNotBlank()) {
                    focus.clearFocus()
                    onConnect(host)
                    host = ""
                }
            },
        ),
    )
}

@Composable
private fun ConnectionRow(
    connection: Connection,
    connected: Boolean,
    compact: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val detail = listOf(if (connection.name.isEmpty()) "" else connection.host, connection.username)
        .filter { it.isNotEmpty() }.joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClickLabel = stringResource(R.string.connect),
                onLongClick = { menu = true },
                onClick = onOpen,
            )
            .heightIn(min = 60.dp)
            .padding(start = if (compact) 0.dp else 8.dp),
        horizontalArrangement =
            if (compact) Arrangement.Center else Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (compact) {
            val spoken = connection.title
            Box(Modifier.semantics { contentDescription = spoken }) {
                Avatar(connection, 44.dp)
                if (connected) {
                    // Ringed, to stand out from the avatar.
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(16.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
                            .padding(3.dp),
                    ) { ConnectedDot() }
                }
                ConnectionMenu(menu, { menu = false }, onEdit, onRemove)
            }
            return@Row
        }
        Avatar(connection, 40.dp)
        Column(Modifier.weight(1f)) {
            Text(
                connection.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            if (detail.isNotEmpty()) {
                Text(
                    detail,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (connected) ConnectedDot()
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(
                    painterResource(R.drawable.ic_more),
                    stringResource(R.string.more_for, connection.title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ConnectionMenu(menu, { menu = false }, onEdit, onRemove)
        }
    }
}

@Composable
private fun ConnectedDot() {
    val label = stringResource(R.string.connected)
    Box(
        Modifier.size(10.dp).background(Connected, CircleShape).semantics { contentDescription = label },
    )
}

@Composable
private fun ConnectionMenu(
    shown: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    DropdownMenu(shown, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.edit)) },
            onClick = { onDismiss(); onEdit() },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.remove)) },
            onClick = { onDismiss(); onRemove() },
        )
    }
}
