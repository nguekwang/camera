package dev.nguekwang.vnitas.ui.common

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import dev.nguekwang.vnitas.core.Format

/**
 * A length or a position on screen (players, editors): the text of [Format.duration] with
 * digits of one width, so a running time does not shift. Every time on screen uses it: the
 * recording timer (rec_timer.xml), the video player (AppPlayer), the music player and the
 * movie editor. Lists and file details put [Format.duration] in their text lines.
 */
@Composable
fun TimeText(ms: Long, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified) {
    Text(Format.duration(ms), modifier = modifier, style = style.copy(fontFeatureSettings = "tnum"), color = color)
}
