package dev.nguekwang.unitas.ui.common

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import dev.nguekwang.unitas.core.Format

/**
 * A length or a position on screen (players, editors): the text of [Format.duration] with
 * digits of one width, so a running time does not shift. The recording timer
 * (res/layout/rec_timer.xml) and the video player (res/layout/exo_player_control_view.xml)
 * are Views; they use the same text and the same digit width (tnum).
 */
@Composable
fun TimeText(ms: Long, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified) {
    Text(Format.duration(ms), modifier = modifier, style = style.copy(fontFeatureSettings = "tnum"), color = color)
}
