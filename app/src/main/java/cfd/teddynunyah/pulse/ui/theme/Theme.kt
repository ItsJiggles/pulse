package cfd.teddynunyah.pulse.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val PulseBackground = Color(0xFF0D0A12)
val PulseSurface = Color(0xFF1A1423)
val PulseSurfaceVariant = Color(0xFF251D31)
val PulsePrimary = Color(0xFFFF4D8D)
val PulseSecondary = Color(0xFF9B6BFF)
val PulseTextPrimary = Color(0xFFF6F1FA)
val PulseTextSecondary = Color(0xFFB3A6C4)
val PulseOutline = Color(0xFF3A2E4B)

private val DarkColorScheme = darkColorScheme(
    primary = PulsePrimary,
    onPrimary = Color(0xFF1A0010),
    secondary = PulseSecondary,
    onSecondary = Color.White,
    background = PulseBackground,
    onBackground = PulseTextPrimary,
    surface = PulseSurface,
    onSurface = PulseTextPrimary,
    surfaceVariant = PulseSurfaceVariant,
    onSurfaceVariant = PulseTextSecondary,
    outline = PulseOutline
)

@Composable
fun PulseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content
    )
}
