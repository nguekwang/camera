package dev.nguekwang.media.ui.files

import dev.nguekwang.media.ui.common.icon
import dev.nguekwang.media.ui.common.CancelButton
import dev.nguekwang.media.ui.common.OkButton
import dev.nguekwang.media.ui.common.DialogTitle
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.paging.compose.collectAsLazyPagingItems
import dev.nguekwang.media.core.Format
import dev.nguekwang.media.core.MediaKind
import dev.nguekwang.media.data.db.DownloadStatus
import dev.nguekwang.media.data.db.FileQuery
import dev.nguekwang.media.data.db.SortOrder
import dev.nguekwang.media.data.db.Source
import dev.nguekwang.media.data.work.WorkScheduler
import dev.nguekwang.media.ui.Actions
import dev.nguekwang.media.ui.MarksViewModel
import dev.nguekwang.media.ui.QueryViewModel
import dev.nguekwang.media.ui.common.EmptyState
import dev.nguekwang.media.ui.common.FileRow
import dev.nguekwang.media.ui.common.SectionHeader
import dev.nguekwang.media.ui.common.SortMenu
import dev.nguekwang.media.ui.music.NameDialog
import java.io.File

private val kindColors = mapOf(
    MediaKind.VIDEO to Color(0xFF7FA7F5),
    MediaKind.AUDIO to Color(0xFF9AD0A1),
    MediaKind.IMAGE to Color(0xFFF2C46D),
    MediaKind.OTHER to Color(0xFF9EA3AD),
)

/** The file manager overview: storage by type, clean-up suggestions, categories, folders. */
@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun FilesScreen(a: Actions) {
    val usage by a.c.db.files().usage().collectAsState(initial = emptyList())
    val dups by a.c.db.files().duplicateGroups().collectAsState(initial = emptyList())
    val dlBytes by a.c.db.downloads().doneBytes().collectAsState(initial = 0L)
    val cacheBytes by produceState(0L, usage) { value = a.c.mediaCacheEvictor.sizeBytes }
    val large by a.c.db.files().largest(1).collectAsState(initial = emptyList())
    val total = usage.sumOf { it.bytes }
    val dupBytes = dups.sumOf { it.size * (it.count - 1) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {},
            actions = { IconButton(onClick = { a.nav.navigate("search") }) { Icon(Icons.Filled.Search, "Search") } },
        )
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Cloud, "B2 usage", tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text("${Format.size(total)}  ${usage.sumOf { it.count }}", style = MaterialTheme.typography.headlineSmall)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                            usage.sortedBy { it.kind }.forEach { u ->
                                if (total > 0 && u.bytes > 0) Box(
                                    Modifier.fillMaxHeight().weight(u.bytes.toFloat() / total)
                                        .background(kindColors[MediaKind.fromCode(u.kind)] ?: Color.Gray)
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        usage.sortedBy { it.kind }.forEach { u ->
                            val k = MediaKind.fromCode(u.kind)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(kindColors[k] ?: Color.Gray))
                                Spacer(Modifier.width(8.dp))
                                Icon(k.icon(), k.label, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.weight(1f))
                                Text("${u.count}  ${Format.size(u.bytes)}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val tint = MaterialTheme.colorScheme.onSurfaceVariant
                            Icon(Icons.Filled.PhoneAndroid, "This device", tint = tint, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Filled.Download, "Downloads", tint = tint, modifier = Modifier.size(16.dp))
                            Text(" ${Format.size(dlBytes)}   ", style = MaterialTheme.typography.bodySmall, color = tint)
                            Icon(Icons.Filled.Cached, "Playback cache", tint = tint, modifier = Modifier.size(16.dp))
                            Text(" ${Format.size(cacheBytes)}", style = MaterialTheme.typography.bodySmall, color = tint)
                        }
                    }
                }
            }
            item { SectionHeader(Icons.Filled.CleaningServices) }
            item {
                CleanCard(Icons.Filled.ContentCopy, "Duplicate files",
                    if (dups.isEmpty()) "0" else "${dups.size}  \u2212${Format.size(dupBytes)}",
                    enabled = dups.isNotEmpty()) { a.nav.navigate("cleanup/dup") }
            }
            item {
                CleanCard(Icons.Filled.SdStorage, "Large files",
                    large.firstOrNull()?.let { "${it.name}  ${Format.size(it.size)}" } ?: "0",
                    enabled = large.isNotEmpty()) { a.nav.navigate("cleanup/large") }
            }
            item {
                CleanCard(Icons.Filled.DownloadDone, "Downloaded", Format.size(dlBytes)) { a.nav.navigate("downloads") }
            }
            item {
                CleanCard(Icons.Filled.Cached, "Cache", Format.size(cacheBytes)) { a.nav.navigate("settings") }
            }
            item { SectionHeader(Icons.Filled.Category) }
            item {
                Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KindTile(Icons.Filled.Videocam, "Videos", Modifier.weight(1f)) { a.nav.navigate("videos") }
                    KindTile(Icons.Filled.MusicNote, "Music", Modifier.weight(1f)) { a.nav.navigate("music") }
                    KindTile(Icons.Filled.Image, "Photos", Modifier.weight(1f)) { a.nav.navigate("photos") }
                    KindTile(Icons.AutoMirrored.Filled.InsertDriveFile, "Other", Modifier.weight(1f)) { a.nav.navigate("list/other") }
                }
            }
            item { SectionHeader(Icons.Filled.Folder) }
            item {
                ListItem(
                    modifier = Modifier.clickable { a.nav.navigate("browse?path=") },
                    leadingContent = { Icon(Icons.Filled.Folder, "Browse B2 folders") },
                    headlineContent = { Text("/") },
                )
            }
            item {
                ListItem(
                    modifier = Modifier.clickable { a.nav.navigate("local") },
                    leadingContent = { Icon(Icons.Filled.PhoneAndroid, "Files on this phone") },
                    headlineContent = { Text("/") },
                )
            }
        }
    }
}

/** A cleanup entry: its icon ([label] is for TalkBack only) and a number or size. */
@Composable
private fun CleanCard(icon: ImageVector, label: String, value: String, enabled: Boolean = true, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable(enabled = enabled, onClick = onClick), shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, label, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun KindTile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.clickable(onClick = onClick), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        }
    }
}

/** Folder browser with multi-select, upload and new folder. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun BrowseScreen(a: Actions, path: String) {
    var sort by rememberSaveable { mutableStateOf(SortOrder.NAME) }
    val query = FileQuery(parent = path, sort = sort)
    val vm: QueryViewModel = viewModel(key = query.toString()) { QueryViewModel(a.c, query) }
    val items = vm.items.collectAsLazyPagingItems()
    val folders by a.c.repository.subfolders(path).collectAsState(initial = emptyList())
    val marks: MarksViewModel = viewModel { MarksViewModel(a.c) }
    val favs by marks.favorites.collectAsState()
    val dls by marks.downloaded.collectAsState()
    var selected by remember { mutableStateOf(setOf<String>()) }
    var menu by remember { mutableStateOf<List<String>?>(null) }
    var newFolder by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uploadAll(a, context, uris, path)
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = {
                    Column {
                        Text(if (selected.isNotEmpty()) "${selected.size}" else path.trimEnd('/').substringAfterLast('/').ifEmpty { "B2" }, maxLines = 1)
                        if (selected.isEmpty()) Text("/" + path, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { if (selected.isNotEmpty()) selected = emptySet() else a.nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = {
                    if (selected.isNotEmpty()) {
                        IconButton(onClick = { menu = selected.toList() }) { Icon(Icons.Filled.MoreVert, "Actions") }
                    } else {
                        IconButton(onClick = { newFolder = true }) { Icon(Icons.Filled.CreateNewFolder, "New folder") }
                        SortMenu(sort) { sort = it }
                    }
                },
            )
            LazyColumn(Modifier.fillMaxSize()) {
                items(folders.size) { i ->
                    val f = folders[i]
                    ListItem(
                        modifier = Modifier.clickable { a.nav.navigate("browse?path=${android.net.Uri.encode(f.path)}") },
                        leadingContent = { Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
                items(items.itemCount) { i ->
                    val f = items[i] ?: return@items
                    FileRow(
                        f,
                        onClick = {
                            if (selected.isNotEmpty()) selected = if (f.path in selected) selected - f.path else selected + f.path
                            else a.open(f, if (f.mediaKind == MediaKind.OTHER) null else FileQuery(parent = path, kinds = setOf(f.mediaKind), sort = sort), -1)
                        },
                        onLongClick = { selected = selected + f.path },
                        selected = f.path in selected,
                        favorite = f.path in favs,
                        downloaded = f.path in dls,
                    )
                }
                if (folders.isEmpty() && items.itemCount == 0) item { EmptyState(Icons.Filled.FolderOpen) }
            }
        }
        if (selected.isEmpty()) FloatingActionButton(
            onClick = { picker.launch(arrayOf("*/*")) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Icon(Icons.Filled.Upload, "Upload") }
    }
    menu?.let { FileActionsSheet(a, it, onDismiss = { menu = null }, onChanged = { selected = emptySet() }) }
    if (newFolder) NameDialog(Icons.Filled.CreateNewFolder, "", onDismiss = { newFolder = false }) { name ->
        newFolder = false
        a.run { a.c.repository.makeFolder(path, name) }
    }
}

/** Duplicate files (same SHA-1 and size) or the largest files. */
@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun CleanupScreen(a: Actions, mode: String) {
    var selected by remember { mutableStateOf(setOf<String>()) }
    var confirm by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    val groups by a.c.db.files().duplicateGroups().collectAsState(initial = emptyList())
    val dupFiles by produceState(emptyList<List<dev.nguekwang.media.data.db.MediaFile>>(), groups, reload) {
        value = if (mode == "dup") groups.take(300).map { a.c.db.files().bySha1(it.sha1, it.size) } else emptyList()
    }
    val large by a.c.db.files().largest(200).collectAsState(initial = emptyList())
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Icon(if (mode == "dup") Icons.Filled.ContentCopy else Icons.Filled.SdStorage, null) },
            navigationIcon = { IconButton(onClick = { a.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                if (mode == "dup" && dupFiles.isNotEmpty()) TextButton(onClick = {
                    // Keep the oldest copy of each group, select the rest.
                    selected = dupFiles.flatMap { g -> g.drop(1).map { it.path } }.toSet()
                }) { Icon(Icons.Filled.Rule, "Select all but the oldest") }
                if (selected.isNotEmpty()) IconButton(onClick = { confirm = true }) { Icon(Icons.Filled.Delete, "Delete selected files") }
            },
        )
        val toggle = { p: String -> selected = if (p in selected) selected - p else selected + p }
        LazyColumn {
            if (mode == "dup") {
                if (dupFiles.isEmpty()) item { EmptyState(Icons.Filled.ContentCopy) }
                dupFiles.forEach { g ->
                    item { SectionHeader(Icons.Filled.ContentCopy, text = "${g.size} \u00d7 ${Format.size(g.first().size)}") }
                    g.forEach { f ->
                        item(key = f.path) {
                            FileRow(f, onClick = { toggle(f.path) }, selected = f.path in selected, subtitle = "/${f.parent}  ${Format.date(f.modified)}")
                        }
                    }
                }
            } else {
                items(large.size) { i ->
                    val f = large[i]
                    FileRow(f, onClick = { toggle(f.path) }, selected = f.path in selected, subtitle = "${Format.size(f.size)}  /${f.parent}")
                }
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { DialogTitle(Icons.Filled.CloudOff, "${selected.size}") },
        // Kept as text: deleting from B2 cannot be undone.
        text = { Text("This cannot be undone") },
        confirmButton = {
            OkButton(danger = true, onClick = {
                confirm = false
                val paths = selected.toList()
                a.run {
                    a.c.db.files().getMany(paths).forEach { a.c.repository.delete(it) }
                    selected = emptySet()
                    reload++
                }
            })
        },
        dismissButton = { CancelButton { confirm = false } },
    )
}

/** Files downloaded for offline use, with progress and removal. */
@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun DownloadsScreen(a: Actions) {
    val downloads by a.c.db.downloads().all().collectAsState(initial = emptyList())
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Icon(Icons.Filled.DownloadDone, null) },
            navigationIcon = { IconButton(onClick = { a.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        )
        if (downloads.isEmpty()) return@Column EmptyState(Icons.Filled.Download)
        LazyColumn {
            items(downloads.size) { i ->
                val d = downloads[i]
                ListItem(
                    modifier = Modifier.clickable {
                        if (d.status == DownloadStatus.DONE) a.run { a.c.repository.get(d.path)?.let { a.open(it, null, 0) } }
                    },
                    headlineContent = { Text(d.path.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Column {
                            when (d.status) {
                                DownloadStatus.DONE -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Check, "Done", modifier = Modifier.size(16.dp))
                                    Text("  ${Format.size(File(d.localPath).length())}")
                                }
                                DownloadStatus.FAILED -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Warning, "Failed", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                    Text("  ${d.error ?: ""}", color = MaterialTheme.colorScheme.error)
                                }
                                else -> {
                                    Text("${Format.size(d.bytes)} / ${Format.size(d.total)}")
                                    LinearProgressIndicator(progress = { if (d.total > 0) d.bytes.toFloat() / d.total else 0f }, modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    },
                    trailingContent = {
                        Row {
                            if (d.status == DownloadStatus.FAILED) IconButton(onClick = { WorkScheduler.download(context, d.path) }) { Icon(Icons.Filled.Refresh, "Retry") }
                            IconButton(onClick = {
                                WorkScheduler.cancelDownload(context, d.path)
                                a.run { a.c.repository.deleteDownload(d.path) }
                            }) { Icon(Icons.Filled.Delete, "Delete from device") }
                        }
                    },
                )
            }
        }
    }
}

/** Favorites, recently played, recently added, other files. */
@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun ListScreen(a: Actions, source: String) {
    val (title, query) = when (source) {
        "recent" -> Icons.Filled.History to FileQuery(source = Source.RECENT_PLAYED)
        "added" -> Icons.Filled.Update to FileQuery(sort = SortOrder.NEWEST, kinds = setOf(MediaKind.VIDEO, MediaKind.AUDIO, MediaKind.IMAGE))
        "other" -> Icons.AutoMirrored.Filled.InsertDriveFile to FileQuery(kinds = setOf(MediaKind.OTHER))
        else -> Icons.Filled.Star to FileQuery(source = Source.FAVORITES)
    }
    val vm: QueryViewModel = viewModel(key = query.toString()) { QueryViewModel(a.c, query) }
    val items = vm.items.collectAsLazyPagingItems()
    var menu by remember { mutableStateOf<String?>(null) }
    var clearHistory by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Icon(title, null) },
            navigationIcon = { IconButton(onClick = { a.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = { if (source == "recent") IconButton(onClick = { clearHistory = true }) { Icon(Icons.Filled.DeleteSweep, "Clear history") } },
        )
        if (items.itemCount == 0) return@Column EmptyState()
        LazyColumn {
            items(items.itemCount) { i ->
                val f = items[i] ?: return@items
                FileRow(f, onClick = { a.open(f, query.copy(kinds = setOf(f.mediaKind)), -1) }, onLongClick = { menu = f.path })
            }
        }
    }
    menu?.let { FileActionsSheet(a, listOf(it), onDismiss = { menu = null }) }
    if (clearHistory) AlertDialog(
        onDismissRequest = { clearHistory = false },
        title = { DialogTitle(Icons.Filled.DeleteSweep) },
        confirmButton = { OkButton({ clearHistory = false; a.run { a.c.db.userData().clearHistory() } }) },
        dismissButton = { CancelButton { clearHistory = false } },
    )
}
