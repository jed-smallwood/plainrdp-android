package io.github.jed_smallwood.plainrdp

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The brand's colours. Gold stays in the logo, where it's a small accent.
private val Navy = Color(0xFF152742)
private val Blue = Color(0xFF1262DE)
private val Sky = Color(0xFF75BDFF)

// The rest are tints and shades of Navy and Blue.
private val Light = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E7FC),
    onPrimaryContainer = Navy,
    secondary = Color(0xFF4A6080),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E3F7),
    onSecondaryContainer = Navy,
    background = Color(0xFFF8FAFD),
    onBackground = Navy,
    surface = Color(0xFFF8FAFD),
    onSurface = Navy,
    surfaceVariant = Color(0xFFE1E8F2),
    onSurfaceVariant = Color(0xFF4B5B73),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF2F6FB),
    surfaceContainer = Color(0xFFEBF0F8),
    surfaceContainerHigh = Color(0xFFE4EBF5),
    surfaceContainerHighest = Color(0xFFDDE5F1),
    outline = Color(0xFF74849C),
    outlineVariant = Color(0xFFC3CEDE),
)

private val Dark = darkColorScheme(
    primary = Sky,
    onPrimary = Navy,
    primaryContainer = Color(0xFF1D4C8F),
    onPrimaryContainer = Color(0xFFDCEBFF),
    secondary = Color(0xFFB4C7E3),
    onSecondary = Navy,
    secondaryContainer = Color(0xFF2B4468),
    onSecondaryContainer = Color(0xFFDCE8F9),
    background = Color(0xFF0E1A2D),
    onBackground = Color(0xFFE8EEF7),
    surface = Color(0xFF0E1A2D),
    onSurface = Color(0xFFE8EEF7),
    surfaceVariant = Color(0xFF263A58),
    onSurfaceVariant = Color(0xFFB2C0D5),
    surfaceContainerLowest = Color(0xFF0A1423),
    surfaceContainerLow = Color(0xFF122138),
    surfaceContainer = Navy,
    surfaceContainerHigh = Color(0xFF1C3151),
    surfaceContainerHighest = Color(0xFF243B5E),
    outline = Color(0xFF8395B0),
    outlineVariant = Color(0xFF344A6B),
)

@Composable
fun PlainRdpTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
