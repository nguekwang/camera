package dev.nguekwang.media.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Dark = darkColorScheme(
    primary = Color(0xFF9CC3FF),
    onPrimary = Color(0xFF0B1B33),
    primaryContainer = Color(0xFF1F3657),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFFB9C6DC),
    background = Color(0xFF0F1115),
    onBackground = Color(0xFFE3E4E8),
    surface = Color(0xFF0F1115),
    onSurface = Color(0xFFE3E4E8),
    surfaceVariant = Color(0xFF22262D),
    onSurfaceVariant = Color(0xFFC1C6D0),
    surfaceContainer = Color(0xFF171A1F),
    surfaceContainerHigh = Color(0xFF1D2026),
    surfaceContainerHighest = Color(0xFF262A31),
    outline = Color(0xFF5A606B),
    error = Color(0xFFFFB4AB),
)

/** Dark only: there is no light scheme and no setting to switch. */
@Composable
fun B2MediaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Dark, content = content)
}
