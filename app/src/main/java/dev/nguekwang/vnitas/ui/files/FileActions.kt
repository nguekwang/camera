package dev.nguekwang.vnitas.ui.files

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.foundation.border
import dev.nguekwang.vnitas.ui.common.AppAlertDialog
import androidx.compose.runtime.setValue
import dev.nguekwang.vnitas.ui.common.ConfirmDialog
import dev.nguekwang.vnitas.ui.common.icon
import dev.nguekwang.vnitas.ui.common.InfoLine
import dev.nguekwang.vnitas.ui.common.CancelButton
import dev.nguekwang.vnitas.ui.common.DialogTitle
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.core.Format
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.core.MediaTypes
import dev.nguekwang.vnitas.data.db.DownloadStatus
import dev.nguekwang.vnitas.data.db.MediaFile
import dev.nguekwang.vnitas.data.work.WorkScheduler
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.NameDialog
import java.io.File

private enum class Dialog { NONE, INFO, RENAME, MOVE, DELETE, PLAYLIST }

/** Where [FileActionsSheet] starts: the whole menu, or straight at one action of the selection bar. */
enum class FileStart { MENU, MOVE, DELETE, DOWNLOAD }

/** Long-press menu for one or more files: the file management actions. */
@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun FileActionsSheet(a: Actions, paths: List<String>, onDismiss: () -> Unit, onChanged: () -> Unit = {}, start: FileStart = FileStart.MENU) {
    val files by produceState<List<MediaFile>>(emptyList(), paths) { value = a.c.db.files().getMany(paths) }
    val downloads by a.c.db.downloads().all().collectAsState(initial = emptyList())
    var dialog by remember { mutableStateOf(when (start) { FileStart.MOVE -> Dialog.MOVE; FileStart.DELETE -> Dialog.DELETE; else -> Dialog.NONE }) }
    val context = LocalContext.current
    if (files.isEmpty()) return
    val single = files.singleOrNull()
    val done = downloads.filter { it.status == DownloadStatus.DONE }.associateBy { it.path }
    val allDownloaded = files.all { it.path in done }
    if (start == FileStart.DOWNLOAD) {
        // Download to this phone straight from the selection bar: no menu.
        androidx.compose.runtime.LaunchedEffect(files) {
            a.download(files.filter { it.path !in done })
            onChanged()
            onDismiss()
        }
        return
    }

    if (dialog == Dialog.NONE) {
        // No see-through shade behind the sheet (owner, 2026-12-31): a #666666 outline marks its edge.
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            // Material shrinks the sheet during the back gesture; the BackHandler below closes it without that.
            properties = androidx.compose.material3.ModalBottomSheetProperties(shouldDismissOnBackPress = false),
            scrimColor = androidx.compose.ui.graphics.Color.Transparent,
            modifier = Modifier.border(1.dp, dev.nguekwang.vnitas.ui.theme.DarkGray, BottomSheetDefaults.ExpandedShape),
        ) {
            dev.nguekwang.vnitas.ui.common.NoDimBehind()
            androidx.activity.compose.BackHandler(onBack = onDismiss)
            Column(Modifier.navigationBarsPadding()) {
                Text(
                    single?.name ?: "${files.size}",
                    style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                )
                val items = mutableListOf<Triple<ImageVector, String, () -> Unit>>()
                fun Item(icon: ImageVector, label: String, onClick: () -> Unit) { items += Triple(icon, label, onClick) }
                if (single != null && single.mediaKind != MediaKind.OTHER) {
                    Item(Icons.Filled.PlayArrow, "Open") { onDismiss(); a.open(single, null, 0) }
                }
                if (allDownloaded) {
                    Item(Icons.Filled.RemoveCircleOutline, "Delete download from device") {
                        a.run { files.forEach { a.c.repository.deleteDownload(it.path) } }
                        onDismiss()
                    }
                } else {
                    Item(Icons.Filled.Download, "Download for offline use") { a.download(files.filter { it.path !in done }); onDismiss() }
                }
                if (single != null && single.path in done) {
                    Item(Icons.Filled.Share, "Share") {
                        val f = File(done.getValue(single.path).localPath)
                        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                            .setType(single.contentType.ifBlank { "application/octet-stream" })
                            .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(android.content.Intent.createChooser(send, single.name))
                        onDismiss()
                    }
                }
                if (files.all { it.mediaKind == MediaKind.AUDIO }) Item(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") { dialog = Dialog.PLAYLIST }
                if (single != null) Item(Icons.Filled.DriveFileRenameOutline, "Rename") { dialog = Dialog.RENAME }
                Item(Icons.AutoMirrored.Filled.DriveFileMove, "Move") { dialog = Dialog.MOVE }
                if (single != null) Item(Icons.Filled.Info, "Details") { dialog = Dialog.INFO }
                Item(Icons.Filled.CloudOff, "Delete from B2") { dialog = Dialog.DELETE }
                ActionGrid(items)
            }
        }
    }

    when (dialog) {
        Dialog.INFO -> single?.let { f ->
            AppAlertDialog(
                onDismissRequest = onDismiss,
                title = { DialogTitle(Icons.Filled.Info) },
                text = {
                    Column {
                        InfoLine(Icons.AutoMirrored.Filled.InsertDriveFile, f.name, "Name")
                        InfoLine(Icons.Filled.Folder, "/" + f.parent, "Location")
                        InfoLine(f.mediaKind.icon(), f.ext.uppercase() + if (f.contentType.isNotBlank()) "  " + f.contentType else "", "Type")
                        InfoLine(Icons.Filled.Straighten, "${Format.size(f.size)} (${f.size} B)", "Size")
                        InfoLine(Icons.Filled.Update, Format.date(f.modified), "Modified")
                        f.durationMs?.let { InfoLine(Icons.Filled.Timer, Format.duration(it), "Length") }
                        f.title?.let { InfoLine(Icons.Filled.MusicNote, it, "Title") }
                        f.artist?.let { InfoLine(Icons.Filled.Person, it, "Artists") }
                        f.album?.let { InfoLine(Icons.Filled.Album, it, "Albums") }
                        f.sha1?.let { InfoLine(Icons.Filled.Fingerprint, it, "SHA-1") }
                    }
                },
                confirmButton = { CancelButton(onDismiss) },
            )
        }
        Dialog.RENAME -> single?.let { f ->
            NameDialog(Icons.Filled.DriveFileRenameOutline, f.name, onDismiss = onDismiss) { name ->
                onDismiss()
                if (name.contains('/')) a.message("A name cannot contain /")
                else a.run { a.c.repository.rename(f, f.parent + name); onChanged() }
            }
        }
        Dialog.MOVE -> MoveDialog(a, files.first().parent, onDismiss) { dest ->
            onDismiss()
            a.run {
                files.forEach { f -> a.c.repository.rename(f, dest + f.name) }
                onChanged()
            }
        }
        Dialog.DELETE -> B2DeleteDialog(files.size, onDismiss) {
            onDismiss()
            a.run {
                files.forEach { a.c.repository.delete(it) }
                onChanged()
            }
        }
        Dialog.PLAYLIST -> PlaylistPicker(a, files.map { it.path }, onDismiss)
        Dialog.NONE -> {}
    }
}

/** The actions of the sheet as a grid of icons, four to a row; [label]s are for TalkBack only. */
@Composable
private fun ActionGrid(items: List<Triple<ImageVector, String, () -> Unit>>) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        items.chunked(4).forEach { row ->
            // A short last row is centered (AGENTS.md): the free room is split on both sides.
            val free = (4 - row.size) / 2f
            Row(Modifier.fillMaxWidth()) {
                if (free > 0f) Spacer(Modifier.weight(free))
                row.forEach { (icon, label, onClick) ->
                    IconButton(onClick = onClick, modifier = Modifier.weight(1f).height(64.dp)) { Icon(icon, label) }
                }
                if (free > 0f) Spacer(Modifier.weight(free))
            }
        }
    }
}

@UnstableApi
@Composable
fun MoveDialog(a: Actions, start: String, onDismiss: () -> Unit, onMove: (String) -> Unit) {
    var dest by remember { mutableStateOf(start) }
    val children by a.c.repository.subfolders(dest).collectAsState(initial = emptyList())
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.AutoMirrored.Filled.DriveFileMove) },
        text = {
            Column {
                OutlinedTextField(
                    value = dest, onValueChange = { dest = it }, singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Folder, null) }, prefix = { Text("/") },
                )
                LazyColumn(Modifier.padding(top = 8.dp)) {
                    if (dest.isNotEmpty()) item {
                        ListItem(
                            modifier = Modifier.clickable { dest = MediaTypes.parentOf(dest) },
                            leadingContent = { Icon(Icons.Filled.ArrowUpward, "Parent folder") }, headlineContent = { Text("..") },
                        )
                    }
                    items(children.size) { i ->
                        val f = children[i]
                        ListItem(
                            modifier = Modifier.clickable { dest = f.path },
                            leadingContent = { Icon(Icons.Filled.Folder, null) }, headlineContent = { Text(f.name) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val d = dest.trim().trimStart('/')
                onMove(if (d.isEmpty() || d.endsWith("/")) d else "$d/")
            }) { Icon(Icons.Filled.Check, "Move here") }
        },
        dismissButton = { CancelButton(onDismiss) },
    )
}

@UnstableApi
@Composable
private fun PlaylistPicker(a: Actions, paths: List<String>, onDismiss: () -> Unit) {
    val lists by a.c.repository.playlists().collectAsState(initial = emptyList())
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog(Icons.AutoMirrored.Filled.PlaylistAdd, "", onDismiss = onDismiss) { name ->
            onDismiss()
            a.run {
                val id = a.c.repository.createPlaylist(name)
                a.c.repository.addToPlaylist(id, paths)
            }
        }
        return
    }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.AutoMirrored.Filled.PlaylistAdd) },
        text = {
            LazyColumn {
                // An action, not a record: centered (AGENTS.md).
                item {
                    Box(Modifier.fillMaxWidth().clickable { creating = true }.padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Add, "New playlist")
                    }
                }
                items(lists.size) { i ->
                    val p = lists[i]
                    ListItem(
                        modifier = Modifier.clickable {
                            onDismiss()
                            a.run { a.c.repository.addToPlaylist(p.id, paths) }
                        },
                        headlineContent = { Text(p.name) },
                        supportingContent = { Text("${p.count}") },
                    )
                }
            }
        },
        confirmButton = { CancelButton(onDismiss) },
    )
}

/** Starts the upload of picked files into [folder]. */
@UnstableApi
fun uploadAll(a: Actions, context: android.content.Context, uris: List<android.net.Uri>, folder: String) {
    for (uri in uris) {
        // Keep read access until the background upload has run.
        runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: continue
        WorkScheduler.upload(context, uri, folder + name.replace('/', '_'))
    }
}

/** Asks before deleting [count] files from B2. */
@Composable
fun B2DeleteDialog(count: Int, onDismiss: () -> Unit, onOk: () -> Unit) {
    // Kept as text: deleting from B2 cannot be undone.
    ConfirmDialog(Icons.Filled.CloudOff, "$count", onDismiss, danger = true, text = { Text("This cannot be undone", textAlign = androidx.compose.ui.text.style.TextAlign.Center) }, onOk = onOk)
}
