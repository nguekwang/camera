package dev.nguekwang.media.ui.files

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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.media.core.Format
import dev.nguekwang.media.core.MediaKind
import dev.nguekwang.media.core.MediaTypes
import dev.nguekwang.media.data.db.DownloadStatus
import dev.nguekwang.media.data.db.MediaFile
import dev.nguekwang.media.data.work.WorkScheduler
import dev.nguekwang.media.ui.Actions
import dev.nguekwang.media.ui.music.NameDialog
import java.io.File

private enum class Dialog { NONE, INFO, RENAME, MOVE, DELETE, PLAYLIST }

/** Long-press menu for one or more files: the file management actions. */
@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun FileActionsSheet(a: Actions, paths: List<String>, onDismiss: () -> Unit, onChanged: () -> Unit = {}) {
    val files by produceState<List<MediaFile>>(emptyList(), paths) { value = a.c.db.files().getMany(paths) }
    val favs by a.c.db.userData().favoritePaths().collectAsState(initial = emptyList())
    val downloads by a.c.db.downloads().all().collectAsState(initial = emptyList())
    var dialog by remember { mutableStateOf(Dialog.NONE) }
    val context = LocalContext.current
    if (files.isEmpty()) return
    val single = files.singleOrNull()
    val allFav = files.all { it.path in favs }
    val done = downloads.filter { it.status == DownloadStatus.DONE }.associateBy { it.path }
    val allDownloaded = files.all { it.path in done }

    if (dialog == Dialog.NONE) {
        ModalBottomSheet(onDismissRequest = onDismiss) {
            Column(Modifier.navigationBarsPadding()) {
                Text(
                    single?.name ?: "${files.size} 件を選択中",
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                if (single != null && single.mediaKind != MediaKind.OTHER) {
                    Item(Icons.Filled.PlayArrow, "開く") { onDismiss(); a.open(single, null, 0) }
                }
                Item(if (allFav) Icons.Filled.Star else Icons.Filled.StarBorder, if (allFav) "お気に入りから外す" else "お気に入りに追加") {
                    a.run(if (allFav) "お気に入りから外しました" else "お気に入りに追加しました") { files.forEach { a.c.repository.setFavorite(it.path, !allFav) } }
                    onDismiss()
                }
                if (allDownloaded) {
                    Item(Icons.Filled.RemoveCircleOutline, "端末からダウンロードを削除") {
                        a.run("端末から削除しました") { files.forEach { a.c.repository.deleteDownload(it.path) } }
                        onDismiss()
                    }
                } else {
                    Item(Icons.Filled.Download, "ダウンロード(オフラインで使う)") { a.download(files.filter { it.path !in done }); onDismiss() }
                }
                if (single != null && single.path in done) {
                    Item(Icons.Filled.Share, "共有") {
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
                if (files.all { it.mediaKind == MediaKind.AUDIO }) Item(Icons.AutoMirrored.Filled.PlaylistAdd, "プレイリストに追加") { dialog = Dialog.PLAYLIST }
                if (single != null) Item(Icons.Filled.DriveFileRenameOutline, "名前を変更") { dialog = Dialog.RENAME }
                Item(Icons.AutoMirrored.Filled.DriveFileMove, "移動") { dialog = Dialog.MOVE }
                if (single != null) Item(Icons.Filled.Info, "詳細") { dialog = Dialog.INFO }
                Item(Icons.Filled.Delete, "B2から削除") { dialog = Dialog.DELETE }
            }
        }
    }

    when (dialog) {
        Dialog.INFO -> single?.let { f ->
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("詳細") },
                text = {
                    Column {
                        Text("名前: ${f.name}")
                        Text("場所: ${f.parent.ifEmpty { "(ルート)" }}")
                        Text("種類: ${f.mediaKind.label} (${f.ext.uppercase()}${if (f.contentType.isNotBlank()) ", " + f.contentType else ""})")
                        Text("サイズ: ${Format.size(f.size)} (${f.size} バイト)")
                        Text("更新日時: ${Format.date(f.modified)}")
                        f.durationMs?.let { Text("長さ: ${Format.duration(it)}") }
                        f.title?.let { Text("曲名: $it") }
                        f.artist?.let { Text("アーティスト: $it") }
                        f.album?.let { Text("アルバム: $it") }
                        f.sha1?.let { Text("SHA-1: $it", style = MaterialTheme.typography.bodySmall) }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
            )
        }
        Dialog.RENAME -> single?.let { f ->
            NameDialog("名前を変更", f.name, onDismiss = onDismiss) { name ->
                onDismiss()
                if (name.contains('/')) a.message("名前に / は使えません。場所を変えるときは「移動」を使ってください")
                else a.run("名前を変更しました") { a.c.repository.rename(f, f.parent + name); onChanged() }
            }
        }
        Dialog.MOVE -> MoveDialog(a, files.first().parent, onDismiss) { dest ->
            onDismiss()
            a.run("${files.size} 件を移動しました") {
                files.forEach { f -> a.c.repository.rename(f, dest + f.name) }
                onChanged()
            }
        }
        Dialog.DELETE -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("B2から削除しますか") },
            text = { Text("${files.size} 件のファイルをB2から削除します。元に戻せません。") },
            confirmButton = {
                TextButton(onClick = {
                    onDismiss()
                    a.run("削除しました") {
                        files.forEach { a.c.repository.delete(it) }
                        onChanged()
                    }
                }) { Text("削除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
        )
        Dialog.PLAYLIST -> PlaylistPicker(a, files.map { it.path }, onDismiss)
        Dialog.NONE -> {}
    }
}

@Composable
private fun Item(icon: ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Icon(icon, null) },
        headlineContent = { Text(label) },
    )
}

@UnstableApi
@Composable
fun MoveDialog(a: Actions, start: String, onDismiss: () -> Unit, onMove: (String) -> Unit) {
    var dest by remember { mutableStateOf(start) }
    val children by a.c.repository.subfolders(dest).collectAsState(initial = emptyList())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("移動先のフォルダ") },
        text = {
            Column {
                OutlinedTextField(value = dest, onValueChange = { dest = it }, singleLine = true, label = { Text("フォルダ(末尾は /、ルートは空)") })
                LazyColumn(Modifier.padding(top = 8.dp)) {
                    if (dest.isNotEmpty()) item {
                        ListItem(modifier = Modifier.clickable { dest = MediaTypes.parentOf(dest) }, headlineContent = { Text(".. (上のフォルダ)") })
                    }
                    items(children.size) { i ->
                        val f = children[i]
                        ListItem(modifier = Modifier.clickable { dest = f.path }, headlineContent = { Text(f.name + "/") })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val d = dest.trim().trimStart('/')
                onMove(if (d.isEmpty() || d.endsWith("/")) d else "$d/")
            }) { Text("ここに移動") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    )
}

@UnstableApi
@Composable
private fun PlaylistPicker(a: Actions, paths: List<String>, onDismiss: () -> Unit) {
    val lists by a.c.repository.playlists().collectAsState(initial = emptyList())
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog("新しいプレイリスト", "", onDismiss = onDismiss) { name ->
            onDismiss()
            a.run("プレイリストに追加しました") {
                val id = a.c.repository.createPlaylist(name)
                a.c.repository.addToPlaylist(id, paths)
            }
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("プレイリストに追加") },
        text = {
            LazyColumn {
                item { ListItem(modifier = Modifier.clickable { creating = true }, headlineContent = { Text("新しいプレイリスト") }) }
                items(lists.size) { i ->
                    val p = lists[i]
                    ListItem(
                        modifier = Modifier.clickable {
                            onDismiss()
                            a.run("「${p.name}」に追加しました") { a.c.repository.addToPlaylist(p.id, paths) }
                        },
                        headlineContent = { Text(p.name) },
                        supportingContent = { Text("${p.count} 曲") },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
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
    if (uris.isNotEmpty()) a.message("${uris.size} 件のアップロードを始めました")
}
