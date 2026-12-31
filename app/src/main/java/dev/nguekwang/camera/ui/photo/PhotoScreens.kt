package dev.nguekwang.camera.ui.photo

import dev.nguekwang.camera.ui.common.HorreaActions
import dev.nguekwang.camera.ui.common.HorreaHeader
import dev.nguekwang.camera.ui.common.ToolRow
import androidx.compose.foundation.layout.size
import dev.nguekwang.camera.ui.common.InfoLine
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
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
import coil3.compose.SubcomposeAsyncImage
import dev.nguekwang.camera.AppContainer
import dev.nguekwang.camera.core.Format
import dev.nguekwang.camera.core.MediaKind
import dev.nguekwang.camera.data.db.FileQuery
import dev.nguekwang.camera.data.db.MediaFile
import dev.nguekwang.camera.data.db.SortOrder
import dev.nguekwang.camera.image.Thumb
import dev.nguekwang.camera.ui.Actions
import dev.nguekwang.camera.ui.QueryViewModel
import dev.nguekwang.camera.ui.common.EmptyState
import dev.nguekwang.camera.ui.common.SortMenu
import dev.nguekwang.camera.ui.common.Thumbnail
import dev.nguekwang.camera.ui.files.FileActionsSheet
import kotlinx.coroutines.delay
import dev.nguekwang.camera.ui.theme.Ground
import dev.nguekwang.camera.ui.theme.LightGray

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun PhotoGridScreen(a: Actions, header: HorreaHeader = { ToolRow(actions = it) }) {
    var sort by rememberSaveable { mutableStateOf(SortOrder.NEWEST) }
    var byFolder by rememberSaveable { mutableStateOf(false) }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        // Back leaves the opened folder (the phone's back gesture; there is no top bar).
        androidx.activity.compose.BackHandler(enabled = folder != null) { folder = null }
        header {
            HorreaActions(
                onSearch = { a.nav.navigate("search") },
                sort = { SortMenu(sort) { sort = it } },
                view = {
                    IconButton(onClick = { byFolder = !byFolder; folder = null }) {
                        Icon(if (byFolder) Icons.Filled.GridView else Icons.Filled.Folder, if (byFolder) "All photos" else "By folder")
                    }
                },
            )
        }
        folder?.let { f ->
            Row(Modifier.fillMaxWidth().clickable { folder = null }.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", Modifier.size(18.dp))
                Text(" /" + f, maxLines = 1, overflow = TextOverflow.StartEllipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (byFolder && folder == null) {
            val folders by a.c.db.files().photoFolders().collectAsState(initial = emptyList())
            LazyColumn {
                items(folders.size) { i ->
                    val f = folders[i]
                    ListItem(
                        modifier = Modifier.clickable { folder = f.parent },
                        leadingContent = { Icon(Icons.Filled.Folder, null) },
                        headlineContent = { Text("/" + f.parent, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text("${f.count}") },
                    )
                }
            }
            return@Column
        }
        val query = FileQuery(kinds = setOf(MediaKind.IMAGE), sort = sort, parent = folder)
        PhotoGrid(a, query)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun PhotoGrid(a: Actions, query: FileQuery) {
    val vm: QueryViewModel = viewModel(key = query.toString()) { QueryViewModel(a.c, query) }
    val items = vm.items.collectAsLazyPagingItems()
    var menuFor by remember { mutableStateOf<String?>(null) }
    if (items.itemCount == 0) return EmptyState(Icons.Filled.HideImage)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(110.dp),
        contentPadding = PaddingValues(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(items.itemCount) { i ->
            val f = items[i]
            if (f == null) Box(Modifier.aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant))
            else Thumbnail(
                f,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                    .combinedClickable(onClick = { a.open(f, query, i) }, onLongClick = { menuFor = f.path }),
                size = androidx.compose.ui.unit.Dp.Unspecified, corner = 0.dp,
            )
        }
    }
    menuFor?.let { FileActionsSheet(a, listOf(it), onDismiss = { menuFor = null }) }
}

@UnstableApi
class ViewerViewModel(c: AppContainer, query: FileQuery, start: Int) : ViewModel() {
    val items = Pager(
        PagingConfig(pageSize = 30, enablePlaceholders = true, initialLoadSize = 60),
        initialKey = (start - 30).coerceAtLeast(0),
    ) { c.db.files().pagingRaw(query.toQuery()) }.flow.cachedIn(viewModelScope)
}

@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun PhotoViewerScreen(a: Actions, queryId: Int, index: Int, path: String) {
    // Work out the list and where the photo is in it.
    val resolved by produceState<Pair<FileQuery, Int>?>(null, queryId, index, path) {
        var q = dev.nguekwang.camera.ui.QueryHolder.get(queryId)
        var i = index
        if (q == null || i < 0) {
            val file = a.c.repository.get(path)
            if (q != null && file != null) {
                i = a.c.repository.list(q.copy(limit = 20000)).indexOfFirst { it.path == path }
            }
            if (q == null || i < 0) {
                q = FileQuery(kinds = setOf(MediaKind.IMAGE), parent = file?.parent ?: "", sort = SortOrder.NAME)
                i = a.c.repository.list(q).indexOfFirst { it.path == path }.coerceAtLeast(0)
            }
        }
        value = q to i
    }
    val r = resolved
    if (r == null) {
        Box(Modifier.fillMaxSize().background(Ground), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val vm: ViewerViewModel = viewModel(key = "viewer:${r.first}:${r.second}") { ViewerViewModel(a.c, r.first, r.second) }
    val items = vm.items.collectAsLazyPagingItems()
    if (items.itemCount == 0) {
        Box(Modifier.fillMaxSize().background(Ground), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val pager = rememberPagerState(initialPage = r.second.coerceIn(0, items.itemCount - 1)) { items.itemCount }
    var chrome by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var slideshow by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val current = items.peek(pager.currentPage)

    LaunchedEffect(slideshow, pager.currentPage) {
        if (!slideshow) return@LaunchedEffect
        delay(4000)
        if (pager.currentPage < items.itemCount - 1) pager.animateScrollToPage(pager.currentPage + 1) else slideshow = false
    }

    Box(Modifier.fillMaxSize().background(Ground)) {
        HorizontalPager(state = pager, userScrollEnabled = !zoomed, beyondViewportPageCount = 1, key = { it }) { page ->
            val f = items[page]
            if (f == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else ZoomableImage(Thumb(f), f.name, f.path, onTap = { chrome = !chrome }, onZoomChanged = { if (page == pager.currentPage) zoomed = it })
        }
        if (chrome && current != null) {
            Column(Modifier.fillMaxWidth().background(Color(0x99000000)).statusBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { a.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = LightGray) }
                    Text(current.name, color = LightGray, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton(onClick = { slideshow = !slideshow }) {
                        Icon(if (slideshow) Icons.Filled.Pause else Icons.Filled.Slideshow, "Slideshow", tint = LightGray)
                    }
                    IconButton(onClick = { showInfo = !showInfo }) { Icon(Icons.Filled.Info, "Details", tint = LightGray) }
                    IconButton(onClick = { menuFor = current.path }) { Icon(Icons.Filled.MoreVert, "Other", tint = LightGray) }
                }
            }
            if (showInfo) PhotoInfo(a, current, Modifier.align(Alignment.BottomCenter))
        }
    }
    menuFor?.let { FileActionsSheet(a, listOf(it), onDismiss = { menuFor = null }) }
}

@UnstableApi
@Composable
private fun PhotoInfo(a: Actions, f: MediaFile, modifier: Modifier) {
    val taken by produceState(f.takenAt, f.path) { value = f.takenAt ?: PhotoExif.takenAt(a.c, f) }
    Column(modifier.fillMaxWidth().background(Color(0xCC000000)).navigationBarsPadding().padding(16.dp)) {
        Text(f.name, color = LightGray, style = MaterialTheme.typography.titleSmall)
        InfoLine(Icons.Filled.PhotoCamera, taken?.let { Format.date(it) } ?: "?", "Taken", LightGray)
        InfoLine(Icons.Filled.Update, Format.date(f.modified), "Modified", LightGray)
        InfoLine(Icons.Filled.Straighten, Format.size(f.size), "Size", LightGray)
        InfoLine(Icons.Filled.Folder, "/" + f.parent, "Location", LightGray)
    }
}

/**
 * Pinch to zoom (1x to 5x), drag to pan while zoomed, double tap to toggle zoom. Used for the
 * photos in horrea and the snaps opened from the fons tab. [model] is what Coil loads.
 */
@Composable
fun ZoomableImage(model: Any, description: String, key: Any, onTap: () -> Unit, onZoomChanged: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(key) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tap ->
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                            offset = (Offset(size.width / 2f, size.height / 2f) - tap) * 1.5f
                        }
                        onZoomChanged(scale > 1f)
                    },
                )
            }
            .pointerInput(key) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1 || scale > 1f) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 5f)
                            val maxX = size.width * (scale - 1) / 2f
                            val maxY = size.height * (scale - 1) / 2f
                            val o = offset + event.calculatePan()
                            offset = Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (scale <= 1f) offset = Offset.Zero
                    onZoomChanged(scale > 1f)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        SubcomposeAsyncImage(
            model = model,
            contentDescription = description,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
            loading = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } },
            error = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.BrokenImage, "This photo cannot be shown", tint = LightGray, modifier = Modifier.size(56.dp))
                }
            },
        )
    }
}
