package io.github.jed_smallwood.plainrdp

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val REPEAT_DELAY_MS = 400L
private const val REPEAT_MS = 50L

/** The keys that on-screen keyboards leave out. */
@Composable
fun KeyBar(input: RemoteInput, onHide: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Key("Esc") { input.press(Evdev.ESC) }
                Key("Tab") { input.press(Evdev.TAB) }
                ModifierKey.entries.forEach { ModifierToggle(it, input) }
                Key("←", R.string.key_left) { input.press(Evdev.LEFT) }
                Key("↑", R.string.key_up) { input.press(Evdev.UP) }
                Key("↓", R.string.key_down) { input.press(Evdev.DOWN) }
                Key("→", R.string.key_right) { input.press(Evdev.RIGHT) }
                Key("Del") { input.press(Evdev.DELETE) }
                Key("Home") { input.press(Evdev.HOME) }
                Key("End") { input.press(Evdev.END) }
                Key("PgUp") { input.press(Evdev.PAGE_UP) }
                Key("PgDn") { input.press(Evdev.PAGE_DOWN) }
                Key("Ins") { input.press(Evdev.INSERT) }
                for (n in 1..12) Key("F$n") { input.press(Evdev.function(n)) }
            }
            IconButton(onClick = onHide) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.hide_keyboard))
            }
        }
    }
}

/** Repeats while it's held. */
@Composable
private fun Key(label: String, @StringRes description: Int? = null, onPress: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    var repeated by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        repeated = false
        delay(REPEAT_DELAY_MS)
        repeated = true
        while (true) {
            onPress()
            delay(REPEAT_MS)
        }
    }
    val spoken = description?.let { stringResource(it) }
    KeyFace(
        label,
        Modifier
            .clickable(touches, LocalIndication.current, role = Role.Button) {
                if (!repeated) onPress()
                repeated = false
            }
            .semantics { if (spoken != null) contentDescription = spoken },
    )
}

/** A tap holds it for the next key or click; touching and holding locks it. */
@Composable
private fun ModifierToggle(modifier: ModifierKey, input: RemoteInput) {
    val hold = input.modifiers[modifier]
    val state = stringResource(
        when (hold) {
            null -> R.string.key_up_state
            Hold.Once -> R.string.key_once_state
            Hold.Locked -> R.string.key_locked_state
        },
    )
    val colors = MaterialTheme.colorScheme
    Surface(
        color = when (hold) {
            null -> colors.surfaceContainer
            Hold.Once -> colors.secondaryContainer
            Hold.Locked -> colors.primary
        },
        shape = RoundedCornerShape(8.dp),
    ) {
        KeyFace(
            modifier.name,
            Modifier
                .combinedClickable(
                    role = Role.Button,
                    onLongClick = { input.lock(modifier) },
                    onClick = { input.toggle(modifier) },
                )
                .semantics { stateDescription = state },
        )
    }
}

@Composable
private fun KeyFace(label: String, modifier: Modifier) {
    Box(
        modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = LocalContentColor.current)
    }
}
