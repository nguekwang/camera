package dev.nguekwang.vnitas.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.AppContainer
import dev.nguekwang.vnitas.core.Format
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.data.db.FileQuery
import dev.nguekwang.vnitas.data.db.MediaFile
import dev.nguekwang.vnitas.data.db.SortOrder
import dev.nguekwang.vnitas.data.local.LocalMedia
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.QueryHolder
import dev.nguekwang.vnitas.ui.files.FileActionsSheet
import dev.nguekwang.vnitas.ui.photo.PhotoExif
import dev.nguekwang.vnitas.ui.theme.Ground
import dev.nguekwang.vnitas.ui.theme.LightGray

/**
 * What the photo viewer and the video player have in common (owner, 2027-01-02): the list they
 * move through, the symbols and the details over the picture, and how waiting and failing look.
 */
@UnstableApi
object Viewer {
    /**
     * The list a viewer moves through and where the file at [path] is in it: the list it was
     * opened from ([queryId] of [QueryHolder], [index]), so next and previous follow what was on
     * screen. Without one, or when the file is not in it, the file's folder by name.
     */
    suspend fun list(c: AppContainer, queryId: Int, index: Int, path: String, kind: MediaKind): Pair<FileQuery, Int> {
        var q = QueryHolder.get(queryId)
        var i = index
        if (q == null || i < 0) {
            val file = c.repository.get(path)
            if (q != null && file != null) {
                i = c.repository.list(q.copy(limit = 20000)).indexOfFirst { it.path == path }
            }
            if (q == null || i < 0) {
                q = FileQuery(kinds = setOf(kind), parent = file?.parent ?: "", sort = SortOrder.NAME, hideHelperFiles = file?.name?.startsWith(".") != true)
                i = c.repository.list(q).indexOfFirst { it.path == path }.coerceAtLeast(0)
            }
        }
        return q to i
    }
}

/**
 * Everything over the picture of a viewer while its symbols show ([shown]): the thin row with
 * [title], the viewer's [own] symbols, then details and the file menu, the same for a photo and
 * a video. The details open under the row; [onInfo] hears when. The menu's actions are B2's: a
 * file of this phone is managed in local://. [onChanged] runs after the menu renamed, moved or
 * deleted the file.
 */
@UnstableApi
@Composable
fun ViewerChrome(
    a: Actions,
    file: MediaFile?,
    shown: Boolean,
    title: String = file?.name ?: "",
    onInfo: (Boolean) -> Unit = {},
    onChanged: () -> Unit = {},
    own: @Composable RowScope.() -> Unit = {},
) {
    var info by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    if (shown) {
        Column {
            ViewerBar(title) {
                own()
                if (file != null) {
                    IconButton(onClick = { info = !info; onInfo(info) }) { Icon(Icons.Filled.Info, "Details", tint = LightGray) }
                    if (!LocalMedia.isLocal(file.path)) IconButton(onClick = { menuFor = file.path }) { Icon(Icons.Filled.MoreVert, "Other", tint = LightGray) }
                }
            }
            if (info && file != null) ViewerInfo(a.c, file)
        }
    }
    menuFor?.let { FileActionsSheet(a, listOf(it), onDismiss = { menuFor = null }, onChanged = onChanged) }
}

/** The details of the file being watched: a rounded panel, its name centered and its records left-aligned (AGENTS.md). */
@UnstableApi
@Composable
private fun ViewerInfo(c: AppContainer, f: MediaFile) {
    val photo = f.mediaKind == MediaKind.IMAGE
    val taken by produceState(f.takenAt, f.path) { value = f.takenAt ?: if (photo) PhotoExif.takenAt(c, f) else null }
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(Ground).padding(16.dp)) {
        Text(f.name, color = LightGray, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        if (photo) InfoLine(Icons.Filled.PhotoCamera, taken?.let { Format.date(it) } ?: "?", "Taken", LightGray)
        f.durationMs?.let { InfoLine(Icons.Filled.Timer, Format.duration(it), "Length", LightGray) }
        InfoLine(Icons.Filled.Update, Format.date(f.modified), "Modified", LightGray)
        InfoLine(Icons.Filled.Straighten, Format.size(f.size), "Size", LightGray)
        InfoLine(Icons.Filled.Folder, "/" + f.parent.trimStart('/'), "Location", LightGray)
    }
}

/** A viewer waiting for its list, a photo or the next part of a video. */
@Composable
fun ViewerLoading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

/**
 * A photo or a video that cannot be shown: its symbol in the middle, with the reason in words
 * where there is one ([message]) and a symbol to try again where that can help ([onRetry]).
 */
@Composable
fun ViewerError(icon: ImageVector, label: String, message: String? = null, onRetry: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.clip(MaterialTheme.shapes.extraLarge).background(Ground).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, label, tint = LightGray, modifier = Modifier.size(56.dp))
            message?.let { Text(it, color = LightGray, textAlign = alignFor(it)) }
            onRetry?.let { FillButton(onClick = it) { Icon(Icons.Filled.Refresh, "Retry") } }
        }
    }
}
