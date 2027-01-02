package dev.nguekwang.vnitas.ui.music

import dev.nguekwang.vnitas.ui.files.rememberSelection
import dev.nguekwang.vnitas.ui.files.SelectionBar
import dev.nguekwang.vnitas.ui.files.FileStart
import dev.nguekwang.vnitas.ui.common.HorreaActions
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import dev.nguekwang.vnitas.ui.common.NameDialog
import dev.nguekwang.vnitas.ui.common.ConfirmDialog
import dev.nguekwang.vnitas.ui.common.HorreaHeader
import dev.nguekwang.vnitas.ui.common.ToolRow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import dev.nguekwang.vnitas.ui.common.AppDropdownMenu
import dev.nguekwang.vnitas.ui.common.AppMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import dev.nguekwang.vnitas.AppContainer
import dev.nguekwang.vnitas.core.Format
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.data.db.FileQuery
import dev.nguekwang.vnitas.data.db.SortOrder
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.MarksViewModel
import dev.nguekwang.vnitas.ui.QueryViewModel
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.common.FileRow
import dev.nguekwang.vnitas.ui.common.ListRow
import dev.nguekwang.vnitas.ui.files.SelectionRow
import dev.nguekwang.vnitas.ui.common.SortMenu
import dev.nguekwang.vnitas.ui.files.FileActionsSheet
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
fun MusicScreen(a: Actions, header: HorreaHeader = { ToolRow(actions = it) }) {
    var shown by rememberSaveable { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableStateOf(SortOrder.NAME) }
    var viewMenu by remember { mutableStateOf(false) }
    val views = listOf(
        Icons.Filled.MusicNote to "Tracks", Icons.Filled.Album to "Albums",
        Icons.Filled.Person to "Artists", Icons.AutoMirrored.Filled.QueueMusic to "Playlists",
    )
    val pending by a.c.db.files().pendingMetadataCount().collectAsState(initial = 0)
    Column(Modifier.fillMaxSize()) {
        header {
            HorreaActions(
                onSearch = { a.nav.navigate("search") },
                // Only the track list has an order to pick; albums, artists and playlists keep theirs.
                sort = if (shown == 0) ({ SortMenu(sort) { sort = it } }) else null,
                view = {
                    Box {
                        IconButton(onClick = { viewMenu = true }) { Icon(views[shown].first, views[shown].second) }
                        AppDropdownMenu(expanded = viewMenu, onDismissRequest = { viewMenu = false }) {
                            views.forEachIndexed { i, (icon, label) ->
                                AppMenuItem(onClick = { shown = i; viewMenu = false }, selected = i == shown) { Icon(icon, label) }
                            }
                        }
                    }
                },
            )
        }
        if (pending > 0) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Text("  $pending", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when (shown) {
            0 -> SongsList(a, sort)
            1 -> AlbumsList(a)
            2 -> ArtistsList(a)
            else -> PlaylistsList(a)
        }
    }
}

@UnstableApi
@Composable
private fun SongsList(a: Actions, sort: SortOrder) {
    val query = FileQuery(kinds = setOf(MediaKind.AUDIO), sort = sort)
    val vm: QueryViewModel = viewModel(key = query.toString()) { QueryViewModel(a.c, query) }
    val marks: MarksViewModel = viewModel { MarksViewModel(a.c) }
    val dls by marks.downloaded.collectAsState()
    val progress by marks.progress.collectAsState()
    val items = vm.items.collectAsLazyPagingItems()
    val selection = rememberSelection()
    var deleting by remember { mutableStateOf<String?>(null) }
    val now by a.player.state.collectAsState()
    // No second row: playing all is a tap on the first track, shuffle is in the player.
    if (items.itemCount == 0) {
        EmptyState(Icons.Filled.MusicOff)
        return
    }
    SelectionBar(a, selection)
    LazyColumn {
        items(items.itemCount) { i ->
            val f = items[i] ?: return@items
            FileRow(
                f,
                onClick = { selection.tap(f.path) { a.playMusic(query, i, f) } },
                onLongClick = { selection.toggle(f.path) },
                checked = selection.checked(f.path),
                onSwipe = { deleting = f.path },
                selected = now.mediaId == f.path,
                downloaded = f.path in dls,
                progress = progress[f.path],
                // Title, then the length alone under it: no artist or album (owner, 2027-01-01).
                subtitle = f.durationMs?.let { Format.duration(it) } ?: "",
            )
        }
    }
    deleting?.let { FileActionsSheet(a, listOf(it), onDismiss = { deleting = null }, start = FileStart.DELETE) }
}

@UnstableApi
@Composable
private fun AlbumsList(a: Actions) {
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
private fun ArtistsList(a: Actions) {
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
private fun PlaylistsList(a: Actions) {
    val lists by a.c.repository.playlists().collectAsState(initial = emptyList())
    var creating by remember { mutableStateOf(false) }
    // Picked playlists, by id (the shared selection: a long press starts it).
    val selection = rememberSelection()
    var deleting by remember { mutableStateOf<List<Long>>(emptyList()) }
    SelectionRow(selection) {
        IconButton(onClick = { deleting = lists.map { it.id }.filter { "$it" in selection.paths } }) { Icon(Icons.Filled.Delete, "Delete") }
    }
    LazyColumn {
        if (!selection.active) item {
            // An action, not a record: centered (AGENTS.md).
            Box(Modifier.fillMaxWidth().clickable { creating = true }.padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "New playlist")
            }
        }
        items(lists.size) { i ->
            val p = lists[i]
            // A left swipe asks to delete, the same as the file lists (owner, 2027-01-01).
            dev.nguekwang.vnitas.ui.common.SwipeToDelete({ deleting = listOf(p.id) }) { ListRow(
                // A long press picks playlists, like the other lists; delete is then on the
                // selection row (AGENTS.md: a control only when it is needed).
                title = p.name, subtitle = "${p.count}",
                onClick = { selection.tap("${p.id}") { a.nav.navigate("tracks/playlist/${p.id}") } },
                onLongClick = { selection.toggle("${p.id}") },
                checked = selection.checked("${p.id}"),
                leading = { Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) } },
            ) }
        }
    }
    if (creating) NameDialog(Icons.AutoMirrored.Filled.PlaylistAdd, "", onDismiss = { creating = false }) { name ->
        creating = false
        a.run { a.c.repository.createPlaylist(name) }
    }
    if (deleting.isNotEmpty()) {
        val gone = deleting
        ConfirmDialog(Icons.Filled.Delete, gone.singleOrNull()?.let { id -> lists.firstOrNull { it.id == id }?.name } ?: "${gone.size}", onDismiss = { deleting = emptyList() }) {
            deleting = emptyList()
            selection.clear()
            a.run { gone.forEach { a.c.repository.deletePlaylist(it) } }
        }
    }
}

@Composable
fun Art(path: String?, size: androidx.compose.ui.unit.Dp = 48.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        if (path != null) AsyncImage(model = File(path), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Filled.Album, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


