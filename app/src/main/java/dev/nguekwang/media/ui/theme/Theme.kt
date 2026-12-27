package dev.nguekwang.media.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import dev.nguekwang.media.data.settings.ThemeMode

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

private val Light = lightColorScheme(
    primary = Color(0xFF2E5C9A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E3FF),
    onPrimaryContainer = Color(0xFF001B3E),
    background = Color(0xFFFAFAFC),
    surface = Color(0xFFFAFAFC),
    surfaceVariant = Color(0xFFE6E8EE),
)

@Composable
fun B2MediaTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
