package dev.nguekwang.unitas.ui.horrea

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.Icons
import dev.nguekwang.unitas.ui.common.HorreaHeader
import dev.nguekwang.unitas.ui.common.SubTabs
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.Composable
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.unitas.ui.Actions
import dev.nguekwang.unitas.ui.files.FilesScreen
import dev.nguekwang.unitas.ui.music.MusicScreen
import dev.nguekwang.unitas.ui.photo.PhotoGridScreen
import dev.nguekwang.unitas.ui.video.VideoListScreen

private val HORREA_TABS = listOf(
    Icons.Filled.Videocam to "Videos",
    Icons.Filled.MusicNote to "Music",
    Icons.Filled.Image to "Photos",
    Icons.Filled.Description to "Documents",
)

/**
 * The horrea tab (storage): one bottom tab for what used to be the Videos, Music, Photos and
 * Files tabs (now documents; no Home row). The row of symbols at the top picks which one is shown, and the shown
 * screen's own symbols (search, sort, view) sit on a row under it, at the right end: there is no top bar.
 */
@UnstableApi
@Composable
fun HorreaScreen(a: Actions) {
    val sub by a.horreaSub
    val header: HorreaHeader = { actions ->
        SubTabs(sub, HORREA_TABS, { a.horreaSub.intValue = it }, actions)
    }
    when (sub) {
        0 -> VideoListScreen(a, header)
        1 -> MusicScreen(a, header)
        2 -> PhotoGridScreen(a, header)
        else -> FilesScreen(a, header)
    }
}
