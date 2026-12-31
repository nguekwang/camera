package dev.nguekwang.camera.studio

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop169
import androidx.compose.material.icons.filled.CropPortrait
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dev.nguekwang.camera.core.Format
import dev.nguekwang.camera.ui.Actions
import dev.nguekwang.camera.ui.common.CancelButton
import dev.nguekwang.camera.ui.common.DialogTitle
import dev.nguekwang.camera.ui.common.EmptyState
import dev.nguekwang.camera.ui.common.OkButton
import dev.nguekwang.camera.ui.theme.DarkGray

fun StudioKind.icon(): ImageVector = when (this) {
    StudioKind.IMAGE -> Icons.Filled.Brush
    StudioKind.MUSIC -> Icons.Filled.Piano
    StudioKind.VIDEO -> Icons.Filled.Movie
}

/** A new work's shape: the canvas of an image or the frame of a movie. */
enum class Shape(val width: Int, val height: Int, val icon: ImageVector, val label: String) {
    SQUARE(1080, 1080, Icons.Filled.CropSquare, "1:1"),
    PORTRAIT(1080, 1920, Icons.Filled.CropPortrait, "9:16"),
    LANDSCAPE(1920, 1080, Icons.Filled.Crop169, "16:9"),
}

/**
 * The studio: works made from scratch. One tab each for images, songs, movies and documents; each lists its
 * works (newest first). Tap opens one, long press renames, copies or deletes it, + makes a new one.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun StudioScreen(a: Actions) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // The last tab is documents (DocsPane), which are plain files rather than works.
    val docs = tab == StudioKind.entries.size
    val kind = StudioKind.entries[if (docs) 0 else tab]
    val store = remember(kind) { ProjectStore(context, kind) }
    var version by remember { mutableIntStateOf(0) }
    val projects = remember(kind, version) { store.list() }
    var creating by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Project?>(null) }
    var renaming by remember { mutableStateOf<Project?>(null) }
    var deleting by remember { mutableStateOf<Project?>(null) }

    fun openNew(p: Project) {
        version++
        a.nav.navigate("studio/${kind.dir}/${p.meta.id}")
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            val p = store.create(ProjectStore.defaultName())
            ImageDocIo.createFromPhoto(context, p, uri)?.let { openNew(p) } ?: run {
                store.delete(p.meta.id)
                a.message("\u26A0")
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                StudioKind.entries.forEachIndexed { i, k ->
                    Tab(selected = tab == i, onClick = { tab = i }, icon = { Icon(k.icon(), k.dir) })
                }
                Tab(selected = docs, onClick = { tab = StudioKind.entries.size }, icon = { Icon(Icons.Filled.Description, "doc") })
            }
            if (docs) {
                DocsPane(a)
            } else if (projects.isEmpty()) {
                EmptyState(kind.icon())
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(projects, key = { it.meta.id }) { p ->
                        Box {
                            Row(
                                Modifier.fillMaxWidth()
                                    .combinedClickable(
                                        onClick = { a.nav.navigate("studio/${kind.dir}/${p.meta.id}") },
                                        onLongClick = { menuFor = p },
                                    )
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(DarkGray), contentAlignment = Alignment.Center) {
                                    if (p.thumb.exists()) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context).data(p.thumb).memoryCacheKey("${p.thumb.path}:${p.thumb.lastModified()}").build(),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(kind.icon(), null)
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.meta.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        Format.date(p.meta.modified),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            DropdownMenu(expanded = menuFor == p, onDismissRequest = { menuFor = null }) {
                                DropdownMenuItem(
                                    text = {}, leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, "Rename") },
                                    onClick = { renaming = p; menuFor = null },
                                )
                                DropdownMenuItem(
                                    text = {}, leadingIcon = { Icon(Icons.Filled.ContentCopy, "Copy") },
                                    onClick = {
                                        store.duplicate(p.meta.id, p.meta.name + " 2")
                                        menuFor = null
                                        version++
                                    },
                                )
                                DropdownMenuItem(
                                    text = {}, leadingIcon = { Icon(Icons.Filled.Delete, "Delete") },
                                    onClick = { deleting = p; menuFor = null },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (!docs) FloatingActionButton(
            onClick = {
                if (kind == StudioKind.MUSIC) {
                    val p = store.create(ProjectStore.defaultName())
                    SongIo.save(p, Song.starter())
                    openNew(p)
                } else {
                    creating = true
                }
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Icon(Icons.Filled.Add, "New") }
    }

    if (creating) {
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { DialogTitle(Icons.Filled.Add) },
            text = {
                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                    Shape.entries.forEach { s ->
                        IconButton(onClick = {
                            creating = false
                            val p = store.create(ProjectStore.defaultName())
                            if (kind == StudioKind.IMAGE) ImageDocIo.createBlank(p, s.width, s.height)
                            else MovieIo.save(p, Movie(width = s.width, height = s.height))
                            openNew(p)
                        }) { Icon(s.icon, s.label, modifier = Modifier.size(32.dp)) }
                    }
                    if (kind == StudioKind.IMAGE) {
                        IconButton(onClick = {
                            creating = false
                            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) { Icon(Icons.Filled.Photo, "From a photo", modifier = Modifier.size(32.dp)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { CancelButton { creating = false } },
        )
    }

    renaming?.let { p ->
        var name by remember(p) { mutableStateOf(p.meta.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { DialogTitle(Icons.Filled.DriveFileRenameOutline) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                OkButton(enabled = name.isNotBlank(), onClick = {
                    store.rename(p.meta.id, name.trim())
                    renaming = null
                    version++
                })
            },
            dismissButton = { CancelButton { renaming = null } },
        )
    }

    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { DialogTitle(Icons.Filled.Delete, p.meta.name) },
            confirmButton = {
                OkButton(danger = true, onClick = {
                    store.delete(p.meta.id)
                    deleting = null
                    version++
                })
            },
            dismissButton = { CancelButton { deleting = null } },
        )
    }
}
