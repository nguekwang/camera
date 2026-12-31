package dev.nguekwang.media.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The only three colors of the app, the same as the camera (Google Sheets palette):
// black, dark gray 3 (#666666) for fills and dim text, light gray 3 (#F3F3F3) for
// text and symbols only. Light gray is never used as a fill.
val Black = Color(0xFF000000)
val DarkGray = Color(0xFF666666)
val LightGray = Color(0xFFF3F3F3)

private val Dark = darkColorScheme(
    primary = DarkGray,
    onPrimary = LightGray,
    primaryContainer = DarkGray,
    onPrimaryContainer = LightGray,
    inversePrimary = DarkGray,
    secondary = DarkGray,
    onSecondary = LightGray,
    secondaryContainer = DarkGray,
    onSecondaryContainer = LightGray,
    tertiary = DarkGray,
    onTertiary = LightGray,
    tertiaryContainer = DarkGray,
    onTertiaryContainer = LightGray,
    background = Black,
    onBackground = LightGray,
    surface = Black,
    onSurface = LightGray,
    surfaceVariant = DarkGray,
    onSurfaceVariant = LightGray,
    surfaceTint = Black,
    inverseSurface = DarkGray,
    inverseOnSurface = LightGray,
    surfaceBright = Black,
    surfaceDim = Black,
    surfaceContainerLowest = Black,
    surfaceContainerLow = Black,
    surfaceContainer = Black,
    surfaceContainerHigh = Black,
    surfaceContainerHighest = Black,
    outline = DarkGray,
    outlineVariant = DarkGray,
    scrim = Black,
    error = LightGray,
    onError = Black,
    errorContainer = DarkGray,
    onErrorContainer = LightGray,
)

/** Dark only: there is no light scheme and no setting to switch. */
@Composable
fun B2MediaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Dark, content = content)
}
