package dev.nguekwang.media.ui.music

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
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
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
fun MusicScreen(a: Actions) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val pending by a.c.db.files().pendingMetadataCount().collectAsState(initial = 0)
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("音楽") },
            actions = { IconButton(onClick = { a.nav.navigate("search") }) { Icon(Icons.Filled.Search, "検索") } },
        )
        PrimaryTabRow(selectedTabIndex = tab) {
            listOf("曲", "アルバム", "アーティスト", "プレイリスト").forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
            }
        }
        if (pending > 0) {
            Text(
                "曲名・アルバム情報を読み込み中(残り $pending 曲)",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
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
        Text("${items.itemCount} 曲", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        TextButton(onClick = { a.playMusic(query, 0) }) { Text("すべて再生") }
        TextButton(onClick = {
            a.run {
                val list = a.c.repository.list(query.copy(limit = 1000))
                a.playTracks(list, 0, shuffle = true)
            }
        }) { Text("シャッフル") }
        SortMenu(sort) { sort = it }
    }
    if (items.itemCount == 0) {
        EmptyState("曲がありません", "B2に mp3・m4a・flac などを置くとここに出ます")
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
    if (albums.itemCount == 0) return EmptyState("アルバムがありません")
    LazyColumn {
        items(albums.itemCount) { i ->
            val al = albums[i] ?: return@items
            ListItem(
                modifier = Modifier.clickable { a.nav.navigate("tracks/album/${android.net.Uri.encode(al.albumKey)}") },
                leadingContent = { Art(al.artPath) },
                headlineContent = { Text(al.albumKey.ifEmpty { "(不明なアルバム)" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(listOf(al.artistKey.ifEmpty { "不明なアーティスト" }, "${al.count} 曲").joinToString("  "), maxLines = 1) },
            )
        }
    }
}

@UnstableApi
@Composable
private fun ArtistsTab(a: Actions) {
    val vm: MusicGroupsViewModel = viewModel { MusicGroupsViewModel(a.c) }
    val artists = vm.artists.collectAsLazyPagingItems()
    if (artists.itemCount == 0) return EmptyState("アーティストがありません")
    LazyColumn {
        items(artists.itemCount) { i ->
            val ar = artists[i] ?: return@items
            ListItem(
                modifier = Modifier.clickable { a.nav.navigate("tracks/artist/${android.net.Uri.encode(ar.artistKey.ifEmpty { UNKNOWN_ARTIST_KEY })}") },
                leadingContent = { Icon(Icons.Filled.Person, null) },
                headlineContent = { Text(ar.artistKey.ifEmpty { "不明なアーティスト" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text("${ar.albums} アルバム  ${ar.count} 曲") },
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
                leadingContent = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) },
                headlineContent = { Text("新しいプレイリスト") },
                supportingContent = { Text("曲を長押しして「プレイリストに追加」で曲を入れます") },
            )
        }
        items(lists.size) { i ->
            val p = lists[i]
            ListItem(
                modifier = Modifier.clickable { a.nav.navigate("tracks/playlist/${p.id}") },
                leadingContent = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) },
                headlineContent = { Text(p.name) },
                supportingContent = { Text("${p.count} 曲") },
                trailingContent = { IconButton(onClick = { deleting = p.id }) { Icon(Icons.Filled.Delete, "削除") } },
            )
        }
    }
    if (creating) NameDialog("新しいプレイリスト", "", onDismiss = { creating = false }) { name ->
        creating = false
        a.run("プレイリストを作りました") { a.c.repository.createPlaylist(name) }
    }
    deleting?.let { id ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("プレイリストを削除しますか") },
            text = { Text("曲のファイルは消えません") },
            confirmButton = { TextButton(onClick = { deleting = null; a.run { a.c.repository.deletePlaylist(id) } }) { Text("削除") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("キャンセル") } },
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
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onOk(text.trim()) }, enabled = text.isNotBlank()) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    )
}

