package io.github.jed_smallwood.plainrdp

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp

val LocalAvatarFiles = staticCompositionLocalOf<AvatarFiles> { error("No avatar files") }

/**
 * A connection's picture, or its initials, on its colour. Decoration: its
 * name is always beside it. [chosen] is a picture that isn't saved yet.
 */
@Composable
fun Avatar(connection: Connection, size: Dp, chosen: Bitmap? = null) {
    val files = LocalAvatarFiles.current
    val picture = chosen ?: connection.avatar.ifEmpty { null }?.let(files::load)
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(connection.color.color)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) {
            Image(
                picture.asImageBitmap(),
                contentDescription = null,
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
            )
            return@Box
        }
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
