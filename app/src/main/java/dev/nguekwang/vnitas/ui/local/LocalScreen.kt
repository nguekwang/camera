package dev.nguekwang.vnitas.ui.local

import dev.nguekwang.vnitas.ui.common.ShownIconButton
import dev.nguekwang.vnitas.ui.common.ValueBar
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import dev.nguekwang.vnitas.ui.common.ConfirmDialog
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.WindowInsets
import dev.nguekwang.vnitas.ui.common.ToolRow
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
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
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
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.Format
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.core.MediaTypes
import dev.nguekwang.vnitas.data.db.FileQuery
import dev.nguekwang.vnitas.data.db.SortOrder
import dev.nguekwang.vnitas.data.local.LocalEntry
import dev.nguekwang.vnitas.data.local.LocalFiles
import dev.nguekwang.vnitas.data.local.LocalMedia
import dev.nguekwang.vnitas.data.local.StorageAccess
import dev.nguekwang.vnitas.data.local.DownloadPlace
import dev.nguekwang.vnitas.data.local.Volume
import dev.nguekwang.vnitas.data.work.WorkScheduler
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.MarksViewModel
import dev.nguekwang.vnitas.ui.common.RowProgress
import dev.nguekwang.vnitas.ui.files.ContinueRow
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.common.ErrorBanner
import dev.nguekwang.vnitas.ui.common.SortMenu
import dev.nguekwang.vnitas.ui.common.icon
import dev.nguekwang.vnitas.ui.common.ListRow
import dev.nguekwang.vnitas.ui.common.ThumbBox
import dev.nguekwang.vnitas.ui.common.PathTitle
import dev.nguekwang.vnitas.ui.roots.Roots
import dev.nguekwang.vnitas.ui.files.MoveDialog
import dev.nguekwang.vnitas.ui.common.NameDialog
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

@UnstableApi
@Composable
private fun LocalContent(a: Actions, initialPath: String?, initialSelection: Set<String>) {
    val context = LocalContext.current
    StorageGate {
        // Once access is on, downloads made before it move to local://remote.
        LaunchedEffect(Unit) { runCatching { withContext(Dispatchers.IO) { DownloadPlace.sync(context, a.c) } } }
        // The root may have been changed in temperatio: start again from the new one.
        val volumes = remember { StorageAccess.volumes(context) }
        key(volumes) { Browser(a, context, volumes, initialPath, initialSelection) }
    }
}

/** Shows [content] once the app may read this phone's storage; until then, the key symbol that asks for it. */
@Composable
fun StorageGate(content: @Composable () -> Unit) {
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
    if (granted) return content()
    Column(Modifier.fillMaxSize()) {
        EmptyState(Icons.Filled.Storage, action = Icons.Filled.Key to {
            if (StorageAccess.usesSettingsScreen) {
                try {
                    context.startActivity(StorageAccess.settingsIntent(context))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(StorageAccess.settingsListIntent())
                }
            } else askLegacy.launch(StorageAccess.legacyPermissions)
        })
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@UnstableApi
@Composable
private fun Browser(a: Actions, context: Context, volumes: List<Volume>, initialPath: String?, initialSelection: Set<String>) {
    val scope = rememberCoroutineScope()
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
                // A downloaded file deleted or moved here is no longer a download.
                runCatching { withContext(Dispatchers.IO) { DownloadPlace.sync(context, a.c) } }
                busy = null
                reload++
            }
        }
    }

    val marks: MarksViewModel = viewModel { MarksViewModel(a.c) }
    val progress by marks.progress.collectAsState()
    val positions by remember { a.c.db.userData().positions() }.collectAsState(initial = emptyList())
    // Continue from here: the file of this folder played last, and where it stopped.
    val resume = remember(entries, positions) {
        val byPath = entries.filter { !it.isDir }.associateBy { it.path }
        positions.filter { it.path in byPath }.maxByOrNull { it.updatedAt }?.let { byPath.getValue(it.path) to it }
    }

    /** Videos, music, photos and text open in the app's own viewers, the same as B2's; anything else in the app the user picks. */
    fun open(e: LocalEntry) {
        // Text opens in the document editor; only what the app has no viewer for yet goes outside.
        if (e.kind == MediaKind.OTHER) {
            return if (dev.nguekwang.vnitas.studio.DocLang.known(e.name) && e.size <= dev.nguekwang.vnitas.studio.DocStore.MAX_TEXT) {
                a.go(dev.nguekwang.vnitas.studio.fileDocRoute(e.path))
            } else openOutside(context, e.file, a)
        }
        val file = LocalMedia.of(e.file)
        a.open(file, FileQuery(parent = file.parent, kinds = setOf(e.kind), sort = sort, hideHelperFiles = !showHidden), -1)
    }

    val picked = entries.filter { it.path in selected }.map { it.file }

    // The screen around this one already leaves room for the status and navigation bars.
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Column {
                // No top bar: a thin row with the count or folder on the left and the symbols on the right.
                // Back is the phone's back gesture (clear the selection, then the parent folder, then leave).
                if (selected.isNotEmpty()) {
                    ToolRow(title = { Text("${selected.size}") }) {
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Filled.Close, "Clear selection") }
                            IconButton(onClick = { selected = entries.map { it.path }.toSet() }) { Icon(Icons.Filled.SelectAll, "Select all") }
                            if (picked.size == 1) IconButton(onClick = { ask = Ask.Rename(picked[0]) }) { Icon(Icons.Filled.Edit, "Rename") }
                            IconButton(onClick = { clipboard = Clipboard(picked, move = false); selected = emptySet() }) { Icon(Icons.Filled.ContentCopy, "Copy") }
                            IconButton(onClick = { clipboard = Clipboard(picked, move = true); selected = emptySet() }) { Icon(Icons.AutoMirrored.Filled.DriveFileMove, "Move") }
                            IconButton(onClick = { share(context, picked, a) }) { Icon(Icons.Filled.Share, "Share") }
                            IconButton(onClick = { ask = Ask.Upload(picked) }) { Icon(Icons.Filled.CloudUpload, "Upload to B2") }
                            IconButton(onClick = { ask = Ask.Delete(picked) }) { Icon(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
                        }
                    }
                } else if (dir == null) {
                    // The list of volumes (built-in storage, memory card) is /local itself.
                    ToolRow(title = { PathTitle(Roots.path(Roots.LOCAL)) }) {}
                } else {
                    ToolRow(title = {
                        if (volume != null) Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (volume.removable) Icons.Filled.SdCard else Icons.Filled.Storage, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            // Folder names are the user's own data, so they stay as text.
                            PathTitle(Roots.path(Roots.LOCAL, dir.absolutePath.removePrefix(volume.root.absolutePath)))
                        }
                    }) {
                        IconButton(onClick = { ask = Ask.NewFolder }) { Icon(Icons.Filled.CreateNewFolder, "New folder") }
                        IconButton(onClick = { showHidden = !showHidden }) {
                            Icon(if (showHidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, "Hidden files")
                        }
                        SortMenu(sort) { sort = it }
                    }
                }
                busy?.let { p -> if (p > 0f) LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
        },
        bottomBar = {
            val clip = clipboard
            if (clip != null) BottomAppBar(windowInsets = WindowInsets(0)) {
                // What is on the clipboard and how many, centered (not a sentence, AGENTS.md).
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (clip.move) Icons.AutoMirrored.Filled.DriveFileMove else Icons.Filled.ContentCopy, null)
                    Text("${clip.files.size}", Modifier.padding(start = 8.dp))
                }
                IconButton(onClick = { clipboard = null }) { Icon(Icons.Filled.Close, "Cancel") }
                ShownIconButton(enabled = dir != null && busy == null, onClick = {
                    val target = dir ?: return@ShownIconButton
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
                    if (resume != null && selected.isEmpty()) item { ContinueRow(resume.first.name, resume.second) { open(resume.first) } }
                    items(entries, key = { it.path }) { e ->
                        val isSel = e.path in selected
                        EntryRow(
                            e, isSel, progress[e.path],
                            onClick = {
                                when {
                                    selected.isNotEmpty() -> selected = if (isSel) selected - e.path else selected + e.path
                                    e.isDir -> dirPath = e.path
                                    else -> open(e)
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
        is Ask.Delete -> ConfirmDialog(
            Icons.Filled.Delete, "${q.files.size}", onDismiss = { ask = null }, danger = true,
            text = {
                // Names stay as text so the user sees exactly what goes.
                Column { q.files.take(5).forEach { Text(it.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }; if (q.files.size > 5) Text("+${q.files.size - 5}") }
            },
        ) {
            ask = null
            work { withContext(Dispatchers.IO) { LocalFiles.delete(q.files) } }
        }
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
                Icon(if (v.removable) Icons.Filled.SdCard else Icons.Filled.Storage, if (v.removable) "Memory card" else "Built-in storage",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    val total = v.root.totalSpace
                    val used = total - v.root.freeSpace
                    ValueBar(Format.size(used), Format.size(total), if (total > 0) used.toFloat() / total else 0f)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit): Modifier =
    this.then(Modifier.combinedClickable(interactionSource = null, indication = null, onClick = onClick))

@Composable
private fun EntryRow(e: LocalEntry, selected: Boolean, progress: Float?, onClick: () -> Unit, onLongClick: () -> Unit) {
    ListRow(
        title = e.name,
        subtitle = (if (e.isDir) (if (e.children >= 0) "${e.children}" else "") else Format.size(e.size)) + "  " + Format.date(e.modified),
        onClick = onClick, onLongClick = onLongClick, selected = selected, quiet = true,
        leading = {
            EntryIcon(e, 48.dp)
            RowProgress(progress)
        },
    )
}

@Composable
private fun EntryIcon(e: LocalEntry, size: Dp) {
    val icon: ImageVector = if (e.isDir) Icons.Filled.Folder else if (e.kind == MediaKind.OTHER) Icons.AutoMirrored.Filled.InsertDriveFile else e.kind.icon()
    ThumbBox(if (e.kind == MediaKind.IMAGE) Uri.fromFile(e.file).toString() else null, icon, size = size)
}

private fun mimeOf(file: File): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(MediaTypes.extension(file.name)) ?: "*/*"

/** Opens a file this app has no viewer for, in the app the user picks. */
@UnstableApi
private fun openOutside(context: Context, file: File, a: Actions) {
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
