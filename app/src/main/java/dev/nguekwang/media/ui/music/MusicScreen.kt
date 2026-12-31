package dev.nguekwang.media.ui.music

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import dev.nguekwang.media.ui.common.CancelButton
import dev.nguekwang.media.ui.common.OkButton
import dev.nguekwang.media.ui.common.DialogTitle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import androidx.paging.compose.collectAsLazyPagingItems
import coil3.compose.AsyncImage
import dev.nguekwang.media.AppContainer
import dev.nguekwang.media.core.Format
import dev.nguekwang.media.core.MediaKind
import dev.nguekwang.media.data.db.FileQuery
import dev.nguekwang.media.data.db.SortOrder
import dev.nguekwang.media.ui.Actions
import dev.nguekwang.media.ui.MarksViewModel
import dev.nguekwang.media.ui.QueryViewModel
import dev.nguekwang.media.ui.common.EmptyState
import dev.nguekwang.media.ui.common.FileRow
import dev.nguekwang.media.ui.common.SortMenu
import dev.nguekwang.media.ui.files.FileActionsSheet
import java.io.File

const val UNKNOWN_ARTIST_KEY = "-unknown-"

@UnstableApi
class MusicGroupsViewModel(c: AppContainer) : ViewModel() {
    val albums = Pager(PagingConfig(pageSize = 60)) { c.db.files().albums() }.flow.cachedIn(viewModelScope)
    val artists = Pager(PagingConfig(pageSize = 60)) { c.db.files().artists() }.flow.cachedIn(viewModelScope)
}

@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun MusicScreen(a: Actions, header: @Composable () -> Unit = {}) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var viewMenu by remember { mutableStateOf(false) }
    val views = listOf(
        Icons.Filled.MusicNote to "Tracks", Icons.Filled.Album to "Albums",
        Icons.Filled.Person to "Artists", Icons.AutoMirrored.Filled.QueueMusic to "Playlists",
    )
    val pending by a.c.db.files().pendingMetadataCount().collectAsState(initial = 0)
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {},
            actions = {
                IconButton(onClick = { a.nav.navigate("search") }) { Icon(Icons.Filled.Search, "Search") }
                Box {
                    IconButton(onClick = { viewMenu = true }) { Icon(views[tab].first, views[tab].second) }
                    DropdownMenu(expanded = viewMenu, onDismissRequest = { viewMenu = false }) {
                        views.forEachIndexed { i, (icon, label) ->
                            DropdownMenuItem(
                                text = { Icon(icon, label) },
                                onClick = { tab = i; viewMenu = false },
                            )
                        }
                    }
                }
            },
        )
        header()
        if (pending > 0) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Text("  $pending", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when (tab) {
            0 -> SongsTab(a)
            1 -> AlbumsTab(a)
            2 -> ArtistsTab(a)
            else -> PlaylistsTab(a)
        }
    }
}

@UnstableApi
@Composable
private fun SongsTab(a: Actions) {
    var sort by rememberSaveable { mutableStateOf(SortOrder.NAME) }
    val query = FileQuery(kinds = setOf(MediaKind.AUDIO), sort = sort)
    val vm: QueryViewModel = viewModel(key = query.toString()) { QueryViewModel(a.c, query) }
    val marks: MarksViewModel = viewModel { MarksViewModel(a.c) }
    val favs by marks.favorites.collectAsState()
    val dls by marks.downloaded.collectAsState()
    val items = vm.items.collectAsLazyPagingItems()
    var menuFor by remember { mutableStateOf<String?>(null) }
    val now by a.player.state.collectAsState()
    Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${items.itemCount}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        IconButton(onClick = { a.playMusic(query, 0) }) { Icon(Icons.Filled.PlayArrow, "Play all") }
        IconButton(onClick = {
            a.run {
                val list = a.c.repository.list(query.copy(limit = 1000))
                a.playTracks(list, 0, shuffle = true)
            }
        }) { Icon(Icons.Filled.Shuffle, "Shuffle") }
        SortMenu(sort) { sort = it }
    }
    if (items.itemCount == 0) {
        EmptyState(Icons.Filled.MusicOff)
        return
    }
    LazyColumn {
        items(items.itemCount) { i ->
            val f = items[i] ?: return@items
            FileRow(
                f,
                onClick = { a.playMusic(query, i, f) },
                onLongClick = { menuFor = f.path },
                selected = now.mediaId == f.path,
                favorite = f.path in favs,
                downloaded = f.path in dls,
                subtitle = listOfNotNull(f.artist?.takeIf { it.isNotBlank() }, f.album?.takeIf { it.isNotBlank() } ?: f.albumKey, f.durationMs?.let { Format.duration(it) }).joinToString("  "),
            )
        }
    }
    menuFor?.let { FileActionsSheet(a, listOf(it), onDismiss = { menuFor = null }) }
}

@UnstableApi
@Composable
private fun AlbumsTab(a: Actions) {
    val vm: MusicGroupsViewModel = viewModel { MusicGroupsViewModel(a.c) }
    val albums = vm.albums.collectAsLazyPagingItems()
    if (albums.itemCount == 0) return EmptyState(Icons.Filled.Album)
    LazyColumn {
        items(albums.itemCount) { i ->
            val al = albums[i] ?: return@items
            ListItem(
                modifier = Modifier.clickable { a.nav.navigate("tracks/album/${android.net.Uri.encode(al.albumKey)}") },
                leadingContent = { Art(al.artPath) },
                headlineContent = { Text(al.albumKey.ifEmpty { "?" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(listOf(al.artistKey.ifEmpty { "?" }, "${al.count}").joinToString("  "), maxLines = 1) },
            )
        }
    }
}

@UnstableApi
@Composable
private fun ArtistsTab(a: Actions) {
    val vm: MusicGroupsViewModel = viewModel { MusicGroupsViewModel(a.c) }
    val artists = vm.artists.collectAsLazyPagingItems()
    if (artists.itemCount == 0) return EmptyState(Icons.Filled.Person)
    LazyColumn {
        items(artists.itemCount) { i ->
            val ar = artists[i] ?: return@items
            ListItem(
                modifier = Modifier.clickable { a.nav.navigate("tracks/artist/${android.net.Uri.encode(ar.artistKey.ifEmpty { UNKNOWN_ARTIST_KEY })}") },
                leadingContent = { Icon(Icons.Filled.Person, null) },
                headlineContent = { Text(ar.artistKey.ifEmpty { "?" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Album, "Albums", Modifier.size(14.dp))
                        Text(" ${ar.albums}   ")
                        Icon(Icons.Filled.MusicNote, "Tracks", Modifier.size(14.dp))
                        Text(" ${ar.count}")
                    }
                },
            )
        }
    }
}

@UnstableApi
@Composable
private fun PlaylistsTab(a: Actions) {
    val lists by a.c.repository.playlists().collectAsState(initial = emptyList())
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Long?>(null) }
    LazyColumn {
        item {
            ListItem(
                modifier = Modifier.clickable { creating = true },
                leadingContent = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "New playlist") },
                headlineContent = { Icon(Icons.Filled.Add, null) },
            )
        }
        items(lists.size) { i ->
            val p = lists[i]
            ListItem(
                modifier = Modifier.clickable { a.nav.navigate("tracks/playlist/${p.id}") },
                leadingContent = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) },
                headlineContent = { Text(p.name) },
                supportingContent = { Text("${p.count}") },
                trailingContent = { IconButton(onClick = { deleting = p.id }) { Icon(Icons.Filled.Delete, "Delete") } },
            )
        }
    }
    if (creating) NameDialog(Icons.AutoMirrored.Filled.PlaylistAdd, "", onDismiss = { creating = false }) { name ->
        creating = false
        a.run { a.c.repository.createPlaylist(name) }
    }
    deleting?.let { id ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { DialogTitle(Icons.Filled.Delete, lists.firstOrNull { it.id == id }?.name) },
            confirmButton = { OkButton({ deleting = null; a.run { a.c.repository.deletePlaylist(id) } }) },
            dismissButton = { CancelButton { deleting = null } },
        )
    }
}

@Composable
fun Art(path: String?, size: androidx.compose.ui.unit.Dp = 48.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        if (path != null) AsyncImage(model = File(path), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Filled.Album, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun NameDialog(icon: ImageVector, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(icon) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
        confirmButton = { OkButton({ onOk(text.trim()) }, enabled = text.isNotBlank()) },
        dismissButton = { CancelButton(onDismiss) },
    )
}

