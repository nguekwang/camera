package dev.nguekwang.camera.ui.video

import dev.nguekwang.camera.ui.common.HorreaHeader
import dev.nguekwang.camera.ui.common.ToolRow
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.paging.compose.collectAsLazyPagingItems
import dev.nguekwang.camera.core.Format
import dev.nguekwang.camera.core.MediaKind
import dev.nguekwang.camera.data.db.FileQuery
import dev.nguekwang.camera.data.db.SortOrder
import dev.nguekwang.camera.ui.Actions
import dev.nguekwang.camera.ui.QueryViewModel
import dev.nguekwang.camera.ui.common.EmptyState
import dev.nguekwang.camera.ui.common.SortMenu
import dev.nguekwang.camera.ui.common.Thumbnail
import dev.nguekwang.camera.ui.files.FileActionsSheet

@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun VideoListScreen(a: Actions, header: HorreaHeader = { ToolRow(actions = it) }) {
    var sort by rememberSaveable { mutableStateOf(SortOrder.NEWEST) }
    val query = FileQuery(kinds = setOf(MediaKind.VIDEO), sort = sort)
    val vm: QueryViewModel = viewModel(key = query.toString()) { QueryViewModel(a.c, query) }
    val items = vm.items.collectAsLazyPagingItems()
    var menuFor by rememberSaveable { mutableStateOf<String?>(null) }
    val marks: dev.nguekwang.camera.ui.MarksViewModel = viewModel { dev.nguekwang.camera.ui.MarksViewModel(a.c) }
    val progress by marks.progress.collectAsState()

    Column(Modifier.fillMaxSize()) {
        header {
            IconButton(onClick = { a.nav.navigate("search") }) { Icon(Icons.Filled.Search, "Search") }
            SortMenu(sort) { sort = it }
        }
        if (items.itemCount == 0) {
            EmptyState(Icons.Filled.VideocamOff)
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(170.dp),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items.itemCount) { i ->
                val f = items[i] ?: return@items
                Column(Modifier.combinedClickable(onClick = { a.openVideo(f) }, onLongClick = { menuFor = f.path })) {
                    Box {
                        Thumbnail(f, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f), size = androidx.compose.ui.unit.Dp.Unspecified, corner = 10.dp)
                        progress[f.path]?.let { dev.nguekwang.camera.ui.common.ProgressLine(it, Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 6.dp)) }
                    }
                    Text(f.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                    Text("${Format.size(f.size)}  ${f.ext.uppercase()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    menuFor?.let { path -> FileActionsSheet(a, listOf(path), onDismiss = { menuFor = null }) }
}
