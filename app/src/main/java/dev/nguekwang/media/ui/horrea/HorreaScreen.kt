package dev.nguekwang.media.ui.horrea

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.media.ui.Actions
import dev.nguekwang.media.ui.files.FilesScreen
import dev.nguekwang.media.ui.music.MusicScreen
import dev.nguekwang.media.ui.photo.PhotoGridScreen
import dev.nguekwang.media.ui.video.VideoListScreen

/**
 * The horrea tab (storage): one bottom tab for what used to be the Videos, Music, Photos and
 * Files tabs (no Home row). The row of symbols under the top bar picks which one is shown; each keeps
 * its own screen, so nothing it could do before is lost.
 */
@UnstableApi
@Composable
fun HorreaScreen(a: Actions) {
    val sub by a.horreaSub
    val header: @Composable () -> Unit = {
        PrimaryTabRow(selectedTabIndex = sub) {
            listOf(
                Icons.Filled.Videocam to "Videos",
                Icons.Filled.MusicNote to "Music",
                Icons.Filled.Image to "Photos",
                Icons.Filled.Folder to "Files",
            ).forEachIndexed { i, (icon, label) ->
                Tab(selected = sub == i, onClick = { a.horreaSub.intValue = i }, icon = { Icon(icon, label) })
            }
        }
    }
    when (sub) {
        0 -> VideoListScreen(a, header)
        1 -> MusicScreen(a, header)
        2 -> PhotoGridScreen(a, header)
        else -> FilesScreen(a, header)
    }
}
