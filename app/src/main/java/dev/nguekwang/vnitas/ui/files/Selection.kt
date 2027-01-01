package dev.nguekwang.vnitas.ui.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.ui.Actions

/**
 * The files picked in a horrea list (owner, 2027-01-01, like Gmail): a long press starts it, then
 * a tap picks or drops a row. While it is open the rows show check boxes and [SelectionBar] shows.
 */
@Stable
class Selection {
    var paths by mutableStateOf(emptySet<String>())
        private set
    val active: Boolean get() = paths.isNotEmpty()
    fun toggle(path: String) { paths = if (path in paths) paths - path else paths + path }
    fun clear() { paths = emptySet() }

    /** A row's tap: picks or drops it while a selection is open, otherwise [open]. */
    fun tap(path: String, open: () -> Unit) = if (active) toggle(path) else open()
    /** A row's check box: shown only while a selection is open. */
    fun checked(path: String): Boolean? = if (active) path in paths else null
}

@Composable
fun rememberSelection(): Selection = remember { Selection() }

/**
 * The one row for a selection, the same in every horrea list: drop the selection, how many are
 * picked, move to another folder, delete, download to this phone, and the whole menu. Back drops it.
 */
@UnstableApi
@Composable
fun SelectionBar(a: Actions, selection: Selection) {
    if (!selection.active) return
    BackHandler { selection.clear() }
    var start by remember { mutableStateOf<FileStart?>(null) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { selection.clear() }) { Icon(Icons.Filled.Close, "Clear selection") }
        Text("${selection.paths.size}")
        IconButton(onClick = { start = FileStart.MOVE }) { Icon(Icons.AutoMirrored.Filled.DriveFileMove, "Move") }
        IconButton(onClick = { start = FileStart.DELETE }) { Icon(Icons.Filled.CloudOff, "Delete from B2") }
        IconButton(onClick = { start = FileStart.DOWNLOAD }) { Icon(Icons.Filled.Download, "Download") }
        IconButton(onClick = { start = FileStart.MENU }) { Icon(Icons.Filled.MoreVert, "Actions") }
    }
    start?.let { s ->
        FileActionsSheet(a, selection.paths.toList(), onDismiss = { start = null }, onChanged = { selection.clear() }, start = s)
    }
}
