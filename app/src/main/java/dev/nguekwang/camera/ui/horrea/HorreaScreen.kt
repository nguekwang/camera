package dev.nguekwang.camera.ui.horrea

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.nguekwang.camera.ui.common.HorreaHeader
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
import dev.nguekwang.camera.ui.Actions
import dev.nguekwang.camera.ui.files.FilesScreen
import dev.nguekwang.camera.ui.music.MusicScreen
import dev.nguekwang.camera.ui.photo.PhotoGridScreen
import dev.nguekwang.camera.ui.video.VideoListScreen

/**
 * The horrea tab (storage): one bottom tab for what used to be the Videos, Music, Photos and
 * Files tabs (no Home row). The row of symbols at the top picks which one is shown, and the shown
 * screen's own symbols (search, sort, view) sit at the right end of that row: there is no top bar.
 */
@UnstableApi
@Composable
fun HorreaScreen(a: Actions) {
    val sub by a.horreaSub
    val header: HorreaHeader = { actions ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            PrimaryTabRow(selectedTabIndex = sub, modifier = Modifier.weight(1f)) {
                listOf(
                    Icons.Filled.Videocam to "Videos",
                    Icons.Filled.MusicNote to "Music",
                    Icons.Filled.Image to "Photos",
                    Icons.Filled.Folder to "Files",
                ).forEachIndexed { i, (icon, label) ->
                    Tab(selected = sub == i, onClick = { a.horreaSub.intValue = i }, icon = { Icon(icon, label) })
                }
            }
            actions()
        }
    }
    when (sub) {
        0 -> VideoListScreen(a, header)
        1 -> MusicScreen(a, header)
        2 -> PhotoGridScreen(a, header)
        else -> FilesScreen(a, header)
    }
}
