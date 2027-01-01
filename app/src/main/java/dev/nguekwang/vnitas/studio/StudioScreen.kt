package dev.nguekwang.vnitas.studio

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.nguekwang.vnitas.ui.common.AppAlertDialog
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import dev.nguekwang.vnitas.ui.common.NameDialog
import dev.nguekwang.vnitas.ui.common.ConfirmDialog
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
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Photo
import dev.nguekwang.vnitas.ui.common.AppDropdownMenu
import dev.nguekwang.vnitas.ui.common.AppMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.nguekwang.vnitas.ui.common.AppFab
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import dev.nguekwang.vnitas.core.Format
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.CancelButton
import dev.nguekwang.vnitas.ui.common.DialogTitle
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.common.SubTabs
import dev.nguekwang.vnitas.ui.theme.DarkGray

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
 * The studio: works made from scratch. One sub tab each for images, songs, movies and documents; each lists its
 * works (newest first). Tap opens one, long press renames, copies or deletes it, + makes a new one.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun StudioScreen(a: Actions) {
    val context = LocalContext.current
    var sub by rememberSaveable { mutableIntStateOf(0) }
    // The last sub tab is documents (DocsPane), which are plain files rather than works.
    val docs = sub == StudioKind.entries.size
    // After documents: the ways into folders, git://, remote:// and local:// (owner, 2027-01-01:
    // they belong in officina, not temperatio).
    val roots = sub == StudioKind.entries.size + 1
    val kind = StudioKind.entries[if (docs || roots) 0 else sub]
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
            SubTabs(
                sub,
                StudioKind.entries.map { it.icon() to it.dir } + (Icons.Filled.EditNote to "doc") + (Icons.Filled.Folder to "Folders"),
                { sub = it },
            )
            if (roots) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    dev.nguekwang.vnitas.ui.roots.RootEntries(a)
                }
            } else if (docs) {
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
                            AppDropdownMenu(expanded = menuFor == p, onDismissRequest = { menuFor = null }) {
                                AppMenuItem(onClick = { renaming = p; menuFor = null }) {
                                    Icon(Icons.Filled.DriveFileRenameOutline, "Rename")
                                }
                                AppMenuItem(onClick = {
                                    store.duplicate(p.meta.id, p.meta.name + " 2")
                                    menuFor = null
                                    version++
                                }) { Icon(Icons.Filled.ContentCopy, "Copy") }
                                AppMenuItem(onClick = { deleting = p; menuFor = null }) {
                                    Icon(Icons.Filled.Delete, "Delete")
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!docs && !roots) Column(
            Modifier.align(Alignment.BottomEnd).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // A picture starts at once on a portrait canvas (owner, 2027-01-01: no shape question;
            // turning and cropping change it later). Starting from a photo is its own button.
            if (kind == StudioKind.IMAGE) {
                AppFab(onClick = {
                    pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Icon(Icons.Filled.AddPhotoAlternate, "From a photo") }
                Spacer(Modifier.height(16.dp))
            }
            AppFab(onClick = {
                when (kind) {
                    StudioKind.MUSIC -> {
                        val p = store.create(ProjectStore.defaultName())
                        SongIo.save(p, Song.starter())
                        openNew(p)
                    }
                    StudioKind.IMAGE -> {
                        val p = store.create(ProjectStore.defaultName())
                        ImageDocIo.createBlank(p, Shape.PORTRAIT.width, Shape.PORTRAIT.height)
                        openNew(p)
                    }
                    else -> creating = true
                }
            }) { Icon(Icons.Filled.Add, "New") }
        }
    }

    if (creating) {
        // A movie's shape cannot be changed later, so it is picked first (pictures start at once).
        // Each choice is a frame of the work's own width and height with the kind's symbol inside.
        AppAlertDialog(
            onDismissRequest = { creating = false },
            title = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(kind.icon(), null)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Filled.Add, null)
                }
            },
            text = {
                Row(
                    Modifier.fillMaxWidth().height(80.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Shape.entries.forEach { s ->
                        // The longer side is 64dp, the other one follows the work's ratio.
                        val w = if (s.width >= s.height) 64.dp else 64.dp * s.width / s.height
                        val h = if (s.height >= s.width) 64.dp else 64.dp * s.height / s.width
                        Box(
                            Modifier.size(w, h)
                                .border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(6.dp))
                                .clickable {
                                    creating = false
                                    val p = store.create(ProjectStore.defaultName())
                                    if (kind == StudioKind.IMAGE) ImageDocIo.createBlank(p, s.width, s.height)
                                    else MovieIo.save(p, Movie(width = s.width, height = s.height))
                                    openNew(p)
                                }
                                .semantics { contentDescription = s.label },
                            contentAlignment = Alignment.Center,
                        ) { Icon(kind.icon(), null, Modifier.size(16.dp)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { CancelButton { creating = false } },
        )
    }

    renaming?.let { p ->
        key(p) {
            NameDialog(Icons.Filled.DriveFileRenameOutline, p.meta.name, onDismiss = { renaming = null }) { name ->
                store.rename(p.meta.id, name)
                renaming = null
                version++
            }
        }
    }

    deleting?.let { p ->
        ConfirmDialog(Icons.Filled.Delete, p.meta.name, onDismiss = { deleting = null }, danger = true) {
            store.delete(p.meta.id)
            deleting = null
            version++
        }
    }
}
