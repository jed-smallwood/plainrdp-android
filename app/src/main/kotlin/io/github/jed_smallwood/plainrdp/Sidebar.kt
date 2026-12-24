package io.github.jed_smallwood.plainrdp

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

/** Quick Connect and the saved connections. */
@Composable
fun Sidebar(model: AppModel, screen: () -> AppModel.Screen, modifier: Modifier = Modifier) {
    /** The one being added or changed. */
    var editing by remember { mutableStateOf<Connection?>(null) }
    var removing by remember { mutableStateOf<Connection?>(null) }

    Column(modifier) {
        QuickConnect { model.quickConnect(it, screen()) }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.connections),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = { editing = Connection("") }) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_connection))
            }
        }
        if (model.connections.isEmpty()) {
            Text(
                stringResource(R.string.no_connections),
                Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
            items(model.connections, key = { it.id }) { connection ->
                val session = model.sessions.find { it.connection.id == connection.id }
                ConnectionRow(
                    connection,
                    connected = session?.phase == OpenSession.Phase.Connected,
                    onOpen = { model.open(connection, screen()) },
                    onEdit = { editing = connection },
                    onRemove = { removing = connection },
                )
            }
        }
    }

    editing?.let { connection ->
        ConnectionEditor(
            connection,
            saved = model.isSaved(connection),
            onSave = { model.save(it); editing = null },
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
            .padding(start = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
        if (connected) {
            val label = stringResource(R.string.connected)
            Box(
                Modifier.size(10.dp).background(Connected, CircleShape)
                    .semantics { contentDescription = label },
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(
                    painterResource(R.drawable.ic_more),
                    stringResource(R.string.more_for, connection.title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.edit)) },
                    onClick = { menu = false; onEdit() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.remove)) },
                    onClick = { menu = false; onRemove() },
                )
            }
        }
    }
}
