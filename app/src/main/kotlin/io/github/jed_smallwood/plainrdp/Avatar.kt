package io.github.jed_smallwood.plainrdp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp

/** A connection's initials on its colour. Decoration: its name is always beside it. */
@Composable
fun Avatar(connection: Connection, size: Dp) {
    Box(
        Modifier.size(size).background(connection.color.color, CircleShape).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        // Goes by the circle, not by the text size chosen for the tablet.
        val fontSize = with(LocalDensity.current) { (size * 0.42f).toSp() }
        Text(
            initials(connection.title),
            color = Color.White,
            fontSize = fontSize,
            lineHeight = fontSize,
            fontWeight = FontWeight.Bold,
        )
    }
}
