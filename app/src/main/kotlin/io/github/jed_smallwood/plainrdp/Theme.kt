package io.github.jed_smallwood.plainrdp

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Navy = Color(0xFF152742)
private val Blue = Color(0xFF1262DE)
private val Sky = Color(0xFF75BDFF)

@Composable
fun PlainRdpTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) {
            darkColorScheme(primary = Sky, onPrimary = Navy)
        } else {
            lightColorScheme(primary = Blue, onPrimary = Color.White)
        },
        content = content,
    )
}
