package dev.nguekwang.vnitas.ui.music

import dev.nguekwang.vnitas.ui.files.rememberSelection
import dev.nguekwang.vnitas.ui.files.SelectionBar
import dev.nguekwang.vnitas.ui.files.FileStart
import dev.nguekwang.vnitas.ui.common.FillButton
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.core.Format
import kotlinx.coroutines.flow.first
import dev.nguekwang.vnitas.data.db.MediaFile
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.common.FileRow
import dev.nguekwang.vnitas.ui.files.FileActionsSheet

/** Songs of one album, artist or playlist. */
@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun TrackListScreen(a: Actions, type: String, key: String) {
    var reload by remember { mutableIntStateOf(0) }
    val tracks by produceState<List<MediaFile>?>(null, type, key, reload) {
        value = when (type) {
            "album" -> a.c.db.files().albumTracks(key)
            "artist" -> a.c.db.files().artistTracks(if (key == UNKNOWN_ARTIST_KEY) "" else key)
            else -> a.c.repository.playlistTracks(key.toLongOrNull() ?: -1)
        }
    }
    val title by produceState(key, type, key) {
        value = when (type) {
            "playlist" -> a.c.db.playlists().playlists().first().firstOrNull { it.id.toString() == key }?.name ?: ""
            "artist" -> if (key == UNKNOWN_ARTIST_KEY) "?" else key
            else -> key
        }
    }
    val selection = rememberSelection()
    var deleting by remember { mutableStateOf<String?>(null) }
    val now by a.player.state.collectAsState()
    // How far each track was played, as in every other list (AGENTS.md).
    val marks: dev.nguekwang.vnitas.ui.MarksViewModel = androidx.lifecycle.viewmodel.compose.viewModel { dev.nguekwang.vnitas.ui.MarksViewModel(a.c) }
    val progress by marks.progress.collectAsState()
    Column(Modifier.fillMaxSize()) {
        val list = tracks ?: return@Column
        if (list.isEmpty()) return@Column EmptyState(Icons.Filled.MusicOff)
        // The album, artist or playlist name shares the row with Play all and Shuffle (no top bar).
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f).padding(end = 8.dp))
            FillButton(onClick = { a.playTracks(list, 0) }) { Icon(Icons.Filled.PlayArrow, "Play all") }
            OutlinedButton(onClick = { a.playTracks(list, 0, shuffle = true) }, modifier = Modifier.padding(start = 8.dp)) { Icon(Icons.Filled.Shuffle, "Shuffle") }
        }
        SelectionBar(a, selection)
        LazyColumn {
            items(list.size) { i ->
                val f = list[i]
                FileRow(
                    f,
                    onClick = { selection.tap(f.path) { a.playTracks(list, i) } },
                    onLongClick = { selection.toggle(f.path) },
                    checked = selection.checked(f.path),
                    onSwipe = { deleting = f.path },
                    selected = now.mediaId == f.path,
                    progress = progress[f.path],
                    // Title, then the length alone under it, the same as the track list (owner, 2027-01-01).
                    subtitle = f.durationMs?.let { Format.duration(it) } ?: "",
                    trailing = if (type == "playlist") ({
                        IconButton(onClick = { a.run { a.c.repository.removeFromPlaylist(key.toLong(), f.path); reload++ } }) {
                            Icon(Icons.Filled.Remove, "Remove from playlist")
                        }
                    }) else null,
                )
            }
        }
    }
    deleting?.let { FileActionsSheet(a, listOf(it), onDismiss = { deleting = null; reload++ }, start = FileStart.DELETE) }
}
