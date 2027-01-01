package dev.nguekwang.vnitas.ui.horrea

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.Icons
import dev.nguekwang.vnitas.ui.common.HorreaHeader
import dev.nguekwang.vnitas.ui.common.SubTabs
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.Composable
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.files.FilesScreen
import dev.nguekwang.vnitas.ui.music.MusicScreen
import dev.nguekwang.vnitas.ui.photo.PhotoGridScreen
import dev.nguekwang.vnitas.ui.video.VideoListScreen

private val HORREA_SUB_TABS = listOf(
    Icons.Filled.Videocam to "Videos",
    Icons.Filled.MusicNote to "Music",
    Icons.Filled.Image to "Photos",
    Icons.Filled.Description to "Documents",
)

/**
 * The horrea tab (storage): one bottom tab for what used to be the Videos, Music, Photos and
 * Files tabs, now its four sub tabs (no Home row). The row of sub tabs at the top picks which one is shown, and the shown
 * screen's own symbols (search, sort, view) sit on a row under it, at the right end: there is no top bar.
 */
@UnstableApi
@Composable
fun HorreaScreen(a: Actions) {
    val sub by a.horreaSub
    val header: HorreaHeader = { actions ->
        SubTabs(sub, HORREA_SUB_TABS, { a.horreaSub.intValue = it }, actions)
        // Every sub tab starts with the three top folders, remote:// (B2), local:// (this phone)
        // and git:// (GitHub) (owner, 2027-01-01).
        androidx.compose.foundation.layout.Column {
            dev.nguekwang.vnitas.ui.roots.RootEntries(a)
            dev.nguekwang.vnitas.ui.common.SectionDivider()
        }
    }
    when (sub) {
        0 -> VideoListScreen(a, header)
        1 -> MusicScreen(a, header)
        2 -> PhotoGridScreen(a, header)
        else -> FilesScreen(a, header)
    }
}
