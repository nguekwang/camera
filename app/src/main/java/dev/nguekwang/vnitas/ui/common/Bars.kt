package dev.nguekwang.vnitas.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nguekwang.vnitas.ui.theme.Ground
import dev.nguekwang.vnitas.ui.theme.LightGray

/**
 * The one thin row over a photo or video being watched (snaps from the fons tab, horrea's photos
 * and videos): the title, then the screen's own symbols. There is no back symbol: going back is
 * the device's back gesture (AGENTS.md).
 */
@Composable
fun ViewerBar(title: String, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(Ground).statusBarsPadding().padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = LightGray, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f))
        actions()
    }
}

/**
 * The one thin row of every officina editor (picture, song, movie, document): undo, redo, then
 * the editor's own symbols. It scrolls sideways when they do not fit. There is no back symbol:
 * going back is the device's back gesture (AGENTS.md); each editor saves on it.
 */
@Composable
fun EditorBar(
    canUndo: Boolean,
    onUndo: () -> Unit,
    canRedo: Boolean,
    onRedo: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        ShownIconButton(onClick = onUndo, enabled = canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
        ShownIconButton(onClick = onRedo, enabled = canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, "Redo") }
        actions()
    }
}

/**
 * The one symbol for writing a work out as a file (picture, sound, video): the arrow that brings
 * a file onto the phone, as a download does.
 */
@Composable
fun ExportButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    ShownIconButton(onClick = onClick, enabled = enabled) { Icon(Icons.Filled.Download, label) }
}

/** The one play symbol: ∥ while playing, ▶ while stopped (owner, 2026-12-31). */
@Composable
fun PlayIcon(playing: Boolean, modifier: Modifier = Modifier) {
    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", modifier)
}
