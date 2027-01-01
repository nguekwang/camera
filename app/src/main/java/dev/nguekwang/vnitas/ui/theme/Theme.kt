package dev.nguekwang.vnitas.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import dev.nguekwang.vnitas.R
import androidx.compose.material3.Shapes
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp

// The app uses these three colors and no other (owner, 2026-12-31, Google Sheets palette):
// the ground #333333, dark gray 3 #666666 for fills and lines, light gray 3 #F3F3F3 for text and
// symbols. Light gray is never a fill and dark gray is never text. Nothing is see-through: an
// "off" or unavailable state shows by the symbol's shape, a #666666 fill behind it, or by not
// being there, never by a dimmer color. The only exceptions are what the user makes (photos,
// drawings and their color picker) and the shutter flash.
val Ground = Color(0xFF333333)
val DarkGray = Color(0xFF666666)
val LightGray = Color(0xFFF3F3F3)

private val Dark = darkColorScheme(
    // Material draws text buttons, check marks, sliders, spinners, the focused field's border
    // and the cursor in primary, so it is the text color; filled buttons set #666666 themselves.
    primary = LightGray,
    onPrimary = Ground,
    primaryContainer = DarkGray,
    onPrimaryContainer = LightGray,
    inversePrimary = LightGray,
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

/** The one font of the app, the same as the camera's views (res/font/noto_sans.xml): heavy Noto Sans. */
val Noto = FontFamily(
    Font(R.font.noto_sans_regular, FontWeight.Normal),
    Font(R.font.noto_sans_bold, FontWeight.Bold),
)

/** Material's sizes, every style in [Noto]: no screen falls back to the phone's own font. */
private val Type = Typography().let { t ->
    Typography(
        t.displayLarge.copy(fontFamily = Noto), t.displayMedium.copy(fontFamily = Noto), t.displaySmall.copy(fontFamily = Noto),
        t.headlineLarge.copy(fontFamily = Noto), t.headlineMedium.copy(fontFamily = Noto), t.headlineSmall.copy(fontFamily = Noto),
        t.titleLarge.copy(fontFamily = Noto), t.titleMedium.copy(fontFamily = Noto), t.titleSmall.copy(fontFamily = Noto),
        t.bodyLarge.copy(fontFamily = Noto), t.bodyMedium.copy(fontFamily = Noto), t.bodySmall.copy(fontFamily = Noto),
        t.labelLarge.copy(fontFamily = Noto), t.labelMedium.copy(fontFamily = Noto), t.labelSmall.copy(fontFamily = Noto),
    )
}

private val Selection = TextSelectionColors(handleColor = LightGray, backgroundColor = DarkGray)

/** Silent (AGENTS.md): a long press or a drag never vibrates. */
private object NoHaptics : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

/**
 * Dark only: there is no light scheme and no setting to switch. Silent on every screen
 * (AGENTS.md): no press ripple and no vibration.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VNITASTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Dark, shapes = Round, typography = Type) {
        CompositionLocalProvider(
            // Selected text sits on #666666, not on Material's see-through primary.
            LocalTextSelectionColors provides Selection,
            LocalRippleConfiguration provides null,
            LocalHapticFeedback provides NoHaptics,
            content = content,
        )
    }
}
