package dev.nguekwang.media.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The only three colors of the app, the same as the camera (Google Sheets palette):
// ground #333333 (a dark gray: pure black is not used), dark gray 3 (#666666) for fills and dim text, light gray 3 (#F3F3F3) for
// text and symbols only. Light gray is never used as a fill.
val Ground = Color(0xFF333333)
val DarkGray = Color(0xFF666666)
val LightGray = Color(0xFFF3F3F3)

/** The settings tab's dividers: a gray just a little lighter than the ground (owner, 12/31). */
val Rule = Color(0xFF434343)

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
    background = Ground,
    onBackground = LightGray,
    surface = Ground,
    onSurface = LightGray,
    surfaceVariant = DarkGray,
    onSurfaceVariant = LightGray,
    surfaceTint = Ground,
    inverseSurface = DarkGray,
    inverseOnSurface = LightGray,
    surfaceBright = Ground,
    surfaceDim = Ground,
    surfaceContainerLowest = Ground,
    surfaceContainerLow = Ground,
    surfaceContainer = Ground,
    surfaceContainerHigh = Ground,
    surfaceContainerHighest = Ground,
    outline = DarkGray,
    outlineVariant = DarkGray,
    scrim = Ground,
    error = LightGray,
    onError = Ground,
    errorContainer = DarkGray,
    onErrorContainer = LightGray,
)

/** Dark only: there is no light scheme and no setting to switch. */
@Composable
fun B2MediaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Dark, content = content)
}
