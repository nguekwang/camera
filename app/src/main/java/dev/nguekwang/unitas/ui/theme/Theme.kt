package dev.nguekwang.unitas.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// The only three colors of the app, the same as the camera (Google Sheets palette):
// ground #333333 (a dark gray: pure black is not used), dark gray 3 (#666666) for fills and dim text, light gray 3 (#F3F3F3) for
// text and symbols only. Light gray is never used as a fill.
val Ground = Color(0xFF333333)
val DarkGray = Color(0xFF666666)
val LightGray = Color(0xFFF3F3F3)

/** The temperatio tab's dividers: a gray just a little lighter than the ground (owner, 12/31). */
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

/**
 * No square boxes (owner, 2026-12-31): menus, text fields, cards and sheets get rounder corners
 * than Material's defaults (4, 8, 12, 16 dp); dialogs keep 28 dp, the same as
 * res/values/dimens.xml panel_radius for the camera screen's dialogs.
 */
private val Round = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Dark only: there is no light scheme and no setting to switch. */
@Composable
fun UnitasTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Dark, shapes = Round, content = content)
}
