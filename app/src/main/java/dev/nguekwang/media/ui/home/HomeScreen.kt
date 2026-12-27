package dev.nguekwang.media.ui.home

import dev.nguekwang.media.ui.common.icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.asFlow
import androidx.media3.common.util.UnstableApi
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.nguekwang.media.core.Format
import dev.nguekwang.media.core.MediaKind
import dev.nguekwang.media.data.db.FileQuery
import dev.nguekwang.media.data.db.MediaFile
import dev.nguekwang.media.data.db.SortOrder
import dev.nguekwang.media.data.db.Source
import dev.nguekwang.media.data.settings.AppSettings
import dev.nguekwang.media.ui.Actions
import dev.nguekwang.media.ui.common.EmptyState
import dev.nguekwang.media.ui.common.ErrorBanner
import dev.nguekwang.media.ui.common.SectionHeader
import dev.nguekwang.media.ui.common.Thumbnail

private data class Category(val label: String, val icon: ImageVector, val route: String)

private val categories = listOf(
    Category("Videos", Icons.Filled.Videocam, "videos"),
    Category("Music", Icons.Filled.MusicNote, "music"),
    Category("Photos", Icons.Filled.Image, "photos"),
    Category("Folder", Icons.Filled.Folder, "browse?path="),
    Category("Favorites", Icons.Filled.Star, "list/favorites"),
    Category("Recently played", Icons.Filled.History, "list/recent"),
    Category("Recently added", Icons.Filled.Update, "list/added"),
    Category("Downloads", Icons.Filled.Download, "downloads"),
)

@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun HomeScreen(a: Actions) {
    val settings by a.c.settings.flow.collectAsState(initial = AppSettings())
    val count by a.c.db.files().count().collectAsState(initial = 0)
    val context = LocalContext.current
    val syncing by produceState(false) {
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkLiveData("sync-now").asFlow().collect { list ->
            value = list.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
        }
    }
    val recentPlayed by produceState(emptyList<MediaFile>(), count) {
        value = a.c.repository.list(FileQuery(source = Source.RECENT_PLAYED, limit = 20))
    }
    val recentAdded by produceState(emptyList<MediaFile>(), count) {
        value = a.c.repository.list(FileQuery(kinds = setOf(MediaKind.VIDEO, MediaKind.AUDIO, MediaKind.IMAGE), sort = SortOrder.NEWEST, limit = 20))
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {},
            actions = {
                IconButton(onClick = { a.syncNow() }) { Icon(Icons.Filled.Refresh, "Refresh B2 list") }
                IconButton(onClick = { a.nav.navigate("search") }) { Icon(Icons.Filled.Search, "Search") }
                IconButton(onClick = { a.nav.navigate("settings") }) { Icon(Icons.Filled.Settings, "Settings") }
            },
        )
        if (settings.apiBaseUrl.isBlank()) {
            EmptyState(Icons.Filled.CloudOff, Icons.Filled.Settings to { a.nav.navigate("settings") })
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    when {
                        syncing -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        settings.lastSyncAt > 0 -> Text(
                            "$count  ${Format.date(settings.lastSyncAt)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        else -> Icon(Icons.Filled.CloudOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                }
            }
            if (settings.lastSyncError.isNotEmpty()) item { ErrorBanner(settings.lastSyncError) { a.syncNow() } }
            if (count == 0 && !syncing) item {
                EmptyState(Icons.Filled.CloudSync, Icons.Filled.Refresh to { a.syncNow() })
            }
            item {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { cat ->
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).clickable { a.nav.navigate(cat.route) },
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(cat.icon, cat.label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (recentPlayed.isNotEmpty()) {
                item { SectionHeader(Icons.Filled.History) }
                item { ThumbRow(recentPlayed) { f, i -> a.open(f, FileQuery(source = Source.RECENT_PLAYED), i) } }
            }
            if (recentAdded.isNotEmpty()) {
                item { SectionHeader(Icons.Filled.Update) }
                item {
                    ThumbRow(recentAdded) { f, _ -> a.open(f, FileQuery(kinds = setOf(f.mediaKind), sort = SortOrder.NEWEST), -1) }
                }
            }
        }
    }
}

@Composable
private fun ThumbRow(files: List<MediaFile>, onClick: (MediaFile, Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(files.size) { i ->
            val f = files[i]
            Column(Modifier.width(120.dp).clickable { onClick(f, i) }) {
                Thumbnail(f, size = 120.dp, corner = 12.dp)
                Text(f.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                Icon(f.mediaKind.icon(), f.mediaKind.label, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
            }
        }
    }
}
