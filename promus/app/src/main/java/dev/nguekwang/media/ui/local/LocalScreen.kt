package dev.nguekwang.media.ui.local

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import coil3.compose.SubcomposeAsyncImage
import dev.nguekwang.media.core.ErrorText
import dev.nguekwang.media.core.Format
import dev.nguekwang.media.core.MediaKind
import dev.nguekwang.media.core.MediaTypes
import dev.nguekwang.media.data.db.SortOrder
import dev.nguekwang.media.data.local.LocalEntry
import dev.nguekwang.media.data.local.LocalFiles
import dev.nguekwang.media.data.local.StorageAccess
import dev.nguekwang.media.data.local.Volume
import dev.nguekwang.media.data.work.WorkScheduler
import dev.nguekwang.media.ui.Actions
import dev.nguekwang.media.ui.common.CancelButton
import dev.nguekwang.media.ui.common.DialogTitle
import dev.nguekwang.media.ui.common.EmptyState
import dev.nguekwang.media.ui.common.ErrorBanner
import dev.nguekwang.media.ui.common.OkButton
import dev.nguekwang.media.ui.common.SortMenu
import dev.nguekwang.media.ui.common.icon
import dev.nguekwang.media.ui.files.MoveDialog
import dev.nguekwang.media.ui.music.NameDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Files waiting to be pasted somewhere else. */
private data class Clipboard(val files: List<File>, val move: Boolean)

private sealed interface Ask {
    data object NewFolder : Ask
    data class Rename(val file: File) : Ask
    data class Delete(val files: List<File>) : Ask
    data class Upload(val files: List<File>) : Ask
}

/**
 * The files on this device: storage volumes, then folders. Long press selects;
 * the bar on top then renames, copies, moves, shares, uploads to B2 or deletes.
 * Copy and move put the files on a clipboard; open the destination and paste.
 */
@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun LocalScreen(a: Actions, initialPath: String? = null, initialSelection: Set<String> = emptySet()) {
    // No ripple, sound or vibration when tapping (the owner's rule for every app).
    CompositionLocalProvider(LocalRippleConfiguration provides null) { LocalContent(a, initialPath, initialSelection) }
}

@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
private fun LocalContent(a: Actions, initialPath: String?, initialSelection: Set<String>) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(StorageAccess.granted(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        // The switch is turned on in Android's settings; look again when the user comes back.
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) granted = StorageAccess.granted(context) }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val askLegacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = StorageAccess.granted(context)
    }

    if (!granted) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = { a.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
            EmptyState(Icons.Filled.PhoneAndroid, action = Icons.Filled.Key to {
                if (StorageAccess.usesSettingsScreen) {
                    try {
                        context.startActivity(StorageAccess.settingsIntent(context))
                    } catch (_: ActivityNotFoundException) {
                        context.startActivity(StorageAccess.settingsListIntent())
                    }
                } else askLegacy.launch(StorageAccess.legacyPermissions)
            })
        }
        return
    }
    Browser(a, context, initialPath, initialSelection)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@UnstableApi
@Composable
private fun Browser(a: Actions, context: Context, initialPath: String?, initialSelection: Set<String>) {
    val scope = rememberCoroutineScope()
    val volumes = remember { StorageAccess.volumes(context) }
    // "" is the list of volumes; otherwise an absolute folder path.
    var dirPath by rememberSaveable { mutableStateOf(initialPath ?: if (volumes.size == 1) volumes[0].root.absolutePath else "") }
    var sort by rememberSaveable { mutableStateOf(SortOrder.NAME) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<LocalEntry>>(emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf(initialSelection) }
    var clipboard by remember { mutableStateOf<Clipboard?>(null) }
    var busy by remember { mutableStateOf<Float?>(null) }
    var ask by remember { mutableStateOf<Ask?>(null) }

    val dir = dirPath.takeIf { it.isNotEmpty() }?.let(::File)
    val volume = dir?.let { d -> volumes.filter { d.absolutePath == it.root.absolutePath || d.absolutePath.startsWith(it.root.absolutePath + "/") }.maxByOrNull { it.root.absolutePath.length } }

    var firstLoad by remember { mutableStateOf(true) }
    LaunchedEffect(dirPath, sort, showHidden, reload) {
        if (!firstLoad) selected = emptySet()
        firstLoad = false
        if (dir == null) { entries = emptyList(); loadError = null; return@LaunchedEffect }
        try {
            entries = withContext(Dispatchers.IO) { LocalFiles.list(dir, showHidden, sort) }
            loadError = null
        } catch (e: Exception) {
            entries = emptyList()
            loadError = ErrorText.of(e)
        }
    }

    // At the top: the volume list, or the only volume's root when there is one.
    val atTop = dir == null || (volumes.size == 1 && dirPath == volumes[0].root.absolutePath)
    fun goUp() {
        val d = dir ?: return
        dirPath = if (volume != null && d.absolutePath == volume.root.absolutePath) "" else d.parent ?: ""
    }
    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    BackHandler(enabled = selected.isEmpty() && !atTop) { goUp() }

    /** Runs a file operation off the main thread; only a failure is shown. */
    fun work(block: suspend () -> List<File>) {
        scope.launch {
            busy = 0f
            try {
                val changed = block()
                scan(context, changed)
            } catch (e: Exception) {
                a.message(ErrorText.of(e))
            } finally {
                busy = null
                reload++
            }
        }
    }

    val picked = entries.filter { it.path in selected }.map { it.file }

    Scaffold(
        topBar = {
            Column {
                if (selected.isNotEmpty()) {
                    TopAppBar(
                        navigationIcon = { IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Filled.Close, "Clear selection") } },
                        title = { Text("${selected.size}") },
                        actions = {
                            IconButton(onClick = { selected = entries.map { it.path }.toSet() }) { Icon(Icons.Filled.SelectAll, "Select all") }
                            if (picked.size == 1) IconButton(onClick = { ask = Ask.Rename(picked[0]) }) { Icon(Icons.Filled.Edit, "Rename") }
                            IconButton(onClick = { clipboard = Clipboard(picked, move = false); selected = emptySet() }) { Icon(Icons.Filled.ContentCopy, "Copy") }
                            IconButton(onClick = { clipboard = Clipboard(picked, move = true); selected = emptySet() }) { Icon(Icons.AutoMirrored.Filled.DriveFileMove, "Move") }
                            IconButton(onClick = { share(context, picked, a) }) { Icon(Icons.Filled.Share, "Share") }
                            IconButton(onClick = { ask = Ask.Upload(picked) }) { Icon(Icons.Filled.CloudUpload, "Upload to B2") }
                            IconButton(onClick = { ask = Ask.Delete(picked) }) { Icon(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
                        },
                    )
                } else {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = { if (atTop) a.nav.popBackStack() else goUp() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                            }
                        },
                        title = {
                            if (dir != null && volume != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(if (volume.removable) Icons.Filled.SdCard else Icons.Filled.PhoneAndroid, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    // Folder names are the user's own data, so they stay as text.
                                    Text("/" + dir.absolutePath.removePrefix(volume.root.absolutePath).trimStart('/'),
                                        maxLines = 1, overflow = TextOverflow.StartEllipsis, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        },
                        actions = {
                            if (dir != null) {
                                IconButton(onClick = { ask = Ask.NewFolder }) { Icon(Icons.Filled.CreateNewFolder, "New folder") }
                                IconButton(onClick = { showHidden = !showHidden }) {
                                    Icon(if (showHidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, "Hidden files")
                                }
                                SortMenu(sort) { sort = it }
                            }
                        },
                    )
                }
                busy?.let { p -> if (p > 0f) LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
        },
        bottomBar = {
            val clip = clipboard
            if (clip != null) BottomAppBar {
                Icon(if (clip.move) Icons.AutoMirrored.Filled.DriveFileMove else Icons.Filled.ContentCopy, null, Modifier.padding(start = 16.dp))
                Text("${clip.files.size}", Modifier.padding(start = 8.dp).weight(1f))
                IconButton(onClick = { clipboard = null }) { Icon(Icons.Filled.Close, "Cancel") }
                IconButton(enabled = dir != null && busy == null, onClick = {
                    val target = dir ?: return@IconButton
                    clipboard = null
                    work {
                        withContext(Dispatchers.IO) {
                            LocalFiles.transfer(clip.files, target, clip.move) { done, total ->
                                if (total > 0) busy = (done.toFloat() / total).coerceIn(0.01f, 1f)
                            }
                        }
                    }
                }) { Icon(Icons.Filled.ContentPaste, "Paste here") }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                dir == null -> VolumeList(volumes) { dirPath = it.root.absolutePath }
                loadError != null -> ErrorBanner(loadError!!) { reload++ }
                entries.isEmpty() -> EmptyState(Icons.Filled.FolderOpen)
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(entries, key = { it.path }) { e ->
                        val isSel = e.path in selected
                        EntryRow(
                            e, isSel,
                            onClick = {
                                when {
                                    selected.isNotEmpty() -> selected = if (isSel) selected - e.path else selected + e.path
                                    e.isDir -> dirPath = e.path
                                    else -> openFile(context, e.file, a)
                                }
                            },
                            onLongClick = { selected = if (isSel) selected - e.path else selected + e.path },
                        )
                    }
                }
            }
        }
    }

    when (val q = ask) {
        null -> {}
        Ask.NewFolder -> NameDialog(Icons.Filled.CreateNewFolder, "", onDismiss = { ask = null }) { name ->
            ask = null
            val parent = dir ?: return@NameDialog
            work { withContext(Dispatchers.IO) { LocalFiles.createFolder(parent, name) }; emptyList() }
        }
        is Ask.Rename -> NameDialog(Icons.Filled.Edit, q.file.name, onDismiss = { ask = null }) { name ->
            ask = null
            work {
                withContext(Dispatchers.IO) {
                    val before = LocalFiles.filesIn(q.file)
                    before + LocalFiles.filesIn(LocalFiles.rename(q.file, name))
                }
            }
        }
        is Ask.Delete -> AlertDialog(
            onDismissRequest = { ask = null },
            title = { DialogTitle(Icons.Filled.Delete, "${q.files.size}") },
            text = {
                // Names stay as text so the user sees exactly what goes.
                Column { q.files.take(5).forEach { Text(it.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }; if (q.files.size > 5) Text("+${q.files.size - 5}") }
            },
            confirmButton = {
                OkButton({
                    ask = null
                    work { withContext(Dispatchers.IO) { LocalFiles.delete(q.files) } }
                }, danger = true)
            },
            dismissButton = { CancelButton { ask = null } },
        )
        is Ask.Upload -> MoveDialog(a, "", onDismiss = { ask = null }) { dest ->
            ask = null
            work {
                withContext(Dispatchers.IO) {
                    for (src in q.files) {
                        for (f in LocalFiles.filesIn(src)) {
                            val rel = if (src.isDirectory) src.name + "/" + f.relativeTo(src).invariantSeparatorsPath else f.name
                            WorkScheduler.upload(context, Uri.fromFile(f), dest + rel)
                        }
                    }
                }
                emptyList()
            }
        }
    }
}

@Composable
private fun VolumeList(volumes: List<Volume>, onOpen: (Volume) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(volumes, key = { it.root.absolutePath }) { v ->
            Row(
                Modifier.fillMaxWidth().combinedClickableCompat { onOpen(v) }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (v.removable) Icons.Filled.SdCard else Icons.Filled.PhoneAndroid, if (v.removable) "Memory card" else "This phone",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    val total = v.root.totalSpace
                    val used = total - v.root.freeSpace
                    Text("${Format.size(used)} / ${Format.size(total)}", style = MaterialTheme.typography.bodyLarge)
                    if (total > 0) LinearProgressIndicator(progress = { used.toFloat() / total }, Modifier.fillMaxWidth().padding(top = 6.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit): Modifier =
    this.then(Modifier.combinedClickable(interactionSource = null, indication = null, onClick = onClick))

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(e: LocalEntry, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
            .combinedClickable(
                interactionSource = null, indication = null, hapticFeedbackEnabled = false,
                onClick = onClick, onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            EntryIcon(e, 48.dp)
            if (selected) Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.align(Alignment.TopEnd).size(18.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                (if (e.isDir) (if (e.children >= 0) "${e.children}" else "") else Format.size(e.size)) + "  " + Format.date(e.modified),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EntryIcon(e: LocalEntry, size: Dp) {
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val icon: ImageVector = if (e.isDir) Icons.Filled.Folder else if (e.kind == MediaKind.OTHER) Icons.AutoMirrored.Filled.InsertDriveFile else e.kind.icon()
        if (e.kind == MediaKind.IMAGE) {
            SubcomposeAsyncImage(
                model = Uri.fromFile(e.file).toString(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } },
                loading = { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) },
            )
        } else {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun mimeOf(file: File): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(MediaTypes.extension(file.name)) ?: "*/*"

/** Opens a file in the app the user picks. */
@UnstableApi
private fun openFile(context: Context, file: File, a: Actions) {
    val uri = StorageAccess.uriFor(context, file)
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeOf(file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(intent, null))
    } catch (_: ActivityNotFoundException) {
        a.message("No app on this phone can open this file")
    }
}

@UnstableApi
private fun share(context: Context, files: List<File>, a: Actions) {
    val only = files.filter { it.isFile }
    if (only.isEmpty()) {
        a.message("Folders cannot be shared; select files")
        return
    }
    val uris = ArrayList(only.map { StorageAccess.uriFor(context, it) })
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).setType(mimeOf(only[0])).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    }
    intent.clipData = ClipData.newRawUri(null, uris[0]).also { cd -> uris.drop(1).forEach { cd.addItem(ClipData.Item(it)) } }
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent, null))
}

/** Tells the media store about added, moved or removed files, so galleries and players see the change. */
private fun scan(context: Context, files: List<File>) {
    if (files.isEmpty()) return
    MediaScannerConnection.scanFile(context.applicationContext, files.map { it.absolutePath }.distinct().toTypedArray(), null, null)
}
