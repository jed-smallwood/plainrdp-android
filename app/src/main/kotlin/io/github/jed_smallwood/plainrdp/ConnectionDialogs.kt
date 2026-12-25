package io.github.jed_smallwood.plainrdp

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** Adds a connection, or changes one that's [saved]. */
@Composable
fun ConnectionEditor(
    connection: Connection,
    saved: Boolean,
    hasPassword: Boolean,
    hasDesktopPassword: Boolean,
    /** A password is null if it's to stay as it is, and empty to forget it. */
    onSave: (Connection, password: String?, desktopPassword: String?, picture: Bitmap?) -> Unit,
    /** Reads a picture chosen as the avatar. */
    readAvatar: (Uri, onRead: (Bitmap) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    var edited by remember { mutableStateOf(connection) }
    val first = remember { FocusRequester() }
    // Not saved with the screen's state, which can reach the disk.
    val password = remember { TextFieldState() }
    val desktopPassword = remember { TextFieldState() }
    var forget by remember { mutableStateOf(false) }
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    val save = {
        if (edited.host.isNotBlank()) {
            onSave(
                edited.trimmed(),
                password.text.toString().ifEmpty { if (forget) "" else null },
                if (edited.desktopLogin == null) "" else desktopPassword.text.toString().ifEmpty { null },
                picture,
            )
        }
    }
    LaunchedEffect(Unit) { if (connection.host.isEmpty()) first.requestFocus() }
    val scroll = rememberScrollState()

    AlertDialog(
        // A stray tap shouldn't lose what was typed.
        onDismissRequest = {
            val typed = password.text.isNotEmpty() || desktopPassword.text.isNotEmpty()
            if (edited == connection && !typed && !forget && picture == null) onDismiss()
        },
        title = { Text(stringResource(if (saved) R.string.edit_connection else R.string.add_connection)) },
        text = {
            Column(
                Modifier.verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = edited.host,
                    onValueChange = { edited = edited.copy(host = it) },
                    modifier = Modifier.fillMaxWidth().focusRequester(first).keptInView(scroll),
                    label = { Text(stringResource(R.string.computer_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                    ),
                )
                OutlinedTextField(
                    value = edited.name,
                    onValueChange = { edited = edited.copy(name = it) },
                    modifier = Modifier.fillMaxWidth().keptInView(scroll),
                    label = { Text(stringResource(R.string.connection_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next,
                    ),
                )
                OutlinedTextField(
                    value = edited.username,
                    onValueChange = { edited = edited.copy(username = it) },
                    modifier = Modifier.fillMaxWidth().keptInView(scroll),
                    label = { Text(stringResource(R.string.username_optional)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Next,
                    ),
                )
                val keeping = hasPassword && !forget
                OutlinedSecureTextField(
                    state = password,
                    modifier = Modifier.fillMaxWidth().keptInView(scroll),
                    label = { Text(stringResource(R.string.password_optional)) },
                    supportingText = {
                        Text(stringResource(if (keeping) R.string.password_saved else R.string.password_asked))
                    },
                    trailingIcon = if (keeping) {
                        { TextButton(onClick = { forget = true }) { Text(stringResource(R.string.forget)) } }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    onKeyboardAction = { save() },
                )
                DesktopLoginFields(
                    edited.desktopLogin,
                    onChange = { edited = edited.copy(desktopLogin = it) },
                    desktopPassword,
                    hasDesktopPassword,
                    scroll,
                    onDone = save,
                )
                AvatarChoice(
                    edited,
                    picture,
                    onChoose = { uri -> readAvatar(uri) { picture = it } },
                    onRemove = { picture = null; edited = edited.copy(avatar = "") },
                )
                ColorChoice(edited.color) { edited = edited.copy(chosenColor = it) }
            }
        },
        confirmButton = {
            TextButton(onClick = save, enabled = edited.host.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Scrolls to a text field again when the on-screen keyboard makes room for itself. */
@Composable
private fun Modifier.keptInView(scroll: ScrollState): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused, scroll.viewportSize) { if (focused) requester.bringIntoView() }
    return bringIntoViewRequester(requester).onFocusChanged { focused = it.isFocused }
}

/** The login to type into a login screen inside the remote desktop. */
@Composable
private fun DesktopLoginFields(
    login: DesktopLogin?,
    onChange: (DesktopLogin?) -> Unit,
    password: TextFieldState,
    hasPassword: Boolean,
    scroll: ScrollState,
    onDone: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(login != null, role = Role.Switch) { onChange(if (it) DesktopLogin() else null) },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.desktop_login), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.desktop_login_about), style = MaterialTheme.typography.bodySmall)
        }
        Switch(login != null, onCheckedChange = null)
    }
    if (login == null) return
    OutlinedTextField(
        value = login.username,
        onValueChange = { onChange(login.copy(username = it)) },
        modifier = Modifier.fillMaxWidth().keptInView(scroll),
        label = { Text(stringResource(R.string.desktop_username)) },
        supportingText = { Text(stringResource(R.string.desktop_username_about)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
    )
    OutlinedSecureTextField(
        state = password,
        modifier = Modifier.fillMaxWidth().keptInView(scroll),
        label = { Text(stringResource(R.string.desktop_password)) },
        supportingText = if (hasPassword) {
            { Text(stringResource(R.string.password_saved)) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        onKeyboardAction = { onDone() },
    )
}

@Composable
private fun AvatarChoice(
    connection: Connection,
    picture: Bitmap?,
    onChoose: (Uri) -> Unit,
    onRemove: () -> Unit,
) {
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { if (it != null) onChoose(it) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(connection, 56.dp, picture)
        FlowRow {
            TextButton(onClick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }) {
                Text(stringResource(R.string.choose_picture))
            }
            if (picture != null || connection.avatar.isNotEmpty()) {
                TextButton(onClick = onRemove) { Text(stringResource(R.string.remove_picture)) }
            }
        }
    }
}

@Composable
private fun ColorChoice(chosen: AvatarColor, onChoose: (AvatarColor) -> Unit) {
    FlowRow {
        AvatarColor.entries.forEach { color ->
            val name = stringResource(color.label)
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .selectable(color == chosen, role = Role.RadioButton) { onChoose(color) }
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) {
                val ring = if (color == chosen) MaterialTheme.colorScheme.onSurface else Color.Transparent
                Box(
                    Modifier
                        .size(40.dp)
                        .border(2.dp, ring, CircleShape)
                        .padding(5.dp)
                        .background(color.color, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (color == chosen) {
                        Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp), Color.White)
                    }
                }
            }
        }
    }
}

private val AvatarColor.label
    get() = when (this) {
        AvatarColor.Blue -> R.string.blue
        AvatarColor.Purple -> R.string.purple
        AvatarColor.Pink -> R.string.pink
        AvatarColor.Red -> R.string.red
        AvatarColor.Orange -> R.string.orange
        AvatarColor.Green -> R.string.green
        AvatarColor.Teal -> R.string.teal
        AvatarColor.Graphite -> R.string.graphite
    }

/** A question with one thing to go ahead with. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
