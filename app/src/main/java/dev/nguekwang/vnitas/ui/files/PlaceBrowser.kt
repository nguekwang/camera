package dev.nguekwang.vnitas.ui.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.core.MediaTypes
import dev.nguekwang.vnitas.data.db.FileQuery
import dev.nguekwang.vnitas.data.db.MediaFile
import dev.nguekwang.vnitas.data.db.SortOrder
import dev.nguekwang.vnitas.data.local.LocalFiles
import dev.nguekwang.vnitas.data.local.LocalMedia
import dev.nguekwang.vnitas.data.local.StorageAccess
import dev.nguekwang.vnitas.data.local.Volume
import dev.nguekwang.vnitas.studio.DocLang
import dev.nguekwang.vnitas.studio.icon
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.AppAlertDialog
import dev.nguekwang.vnitas.ui.common.CancelButton
import dev.nguekwang.vnitas.ui.common.DialogTitle
import dev.nguekwang.vnitas.ui.common.ErrorBanner
import dev.nguekwang.vnitas.ui.common.FileRow
import dev.nguekwang.vnitas.ui.common.FolderRow
import dev.nguekwang.vnitas.ui.common.NameDialog
import dev.nguekwang.vnitas.ui.common.PathTitle
import dev.nguekwang.vnitas.ui.common.ToolRow
import dev.nguekwang.vnitas.SaveFolder
import dev.nguekwang.vnitas.ui.common.icon
import dev.nguekwang.vnitas.ui.local.StorageGate
import dev.nguekwang.vnitas.ui.roots.Roots
import dev.nguekwang.vnitas.ui.roots.gitIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A folder a dialog can stand in: the list of the three tops, or a folder under one of them. */
sealed interface Place {
    data object Top : Place
    /** A folder on B2: "" or "a/b/". */
    data class Remote(val path: String = "") : Place
    /** A folder on this phone by its absolute path; "" is the list of volumes. */
    data class Local(val path: String = "") : Place
    /** A folder in a repository; no [repo] is the list of repositories. */
    data class Git(val repo: String = "", val branch: String = "", val path: String = "") : Place

    /** The address shown to the user, or null at the top. */
    val title: String? get() = when (this) {
        Top -> null
        is Remote -> Roots.path(Roots.REMOTE, path)
        is Local -> Roots.path(Roots.LOCAL, path)
        is Git -> Roots.path(Roots.GIT, repo, path)
    }

    /** The folder above this one; [volumes] are the top folders of the phone's storage. */
    fun parent(volumes: List<String> = emptyList()): Place = when (this) {
        Top -> Top
        is Remote -> if (path.isEmpty()) Top else Remote(MediaTypes.parentOf(path))
        is Local -> when {
            path.isEmpty() -> Top
            path in volumes -> if (volumes.size == 1) Top else Local()
            else -> Local(File(path).parent ?: "")
        }
        is Git -> when {
            repo.isEmpty() -> Top
            path.isEmpty() -> Git()
            else -> copy(path = path.substringBeforeLast('/', ""))
        }
    }
}

/** One line of a place: a folder to go into ([folder]), or a file ([media] when it is on B2 or this phone). */
class PlaceRow(val name: String, val path: String, val folder: Place? = null, val media: MediaFile? = null, val locked: Boolean = false)

/** What is in a place: [rows] is null while it loads or when it failed ([error]). */
class PlaceContents {
    var rows by mutableStateOf<List<PlaceRow>?>(null)
    var error by mutableStateOf<String?>(null)
    var reload by mutableIntStateOf(0)
}

/** Reads [place]: its folders first, then its files of [kinds] (none: folders only). Only this phone's folders can do without [a]. */
@UnstableApi
@Composable
fun rememberPlaceContents(a: Actions?, place: Place, kinds: Set<MediaKind>, volumes: (android.content.Context) -> List<Volume> = StorageAccess::volumes): PlaceContents {
    val context = LocalContext.current
    val contents = remember(place) { PlaceContents() }
    LaunchedEffect(place, kinds, contents.reload) {
        contents.error = null
        try {
            when (place) {
                Place.Top -> contents.rows = emptyList()
                is Place.Remote -> {
                    val files = if (kinds.isEmpty()) emptyList() else a!!.c.repository.list(FileQuery(parent = place.path, kinds = kinds))
                    a!!.c.repository.subfolders(place.path).collect { folders ->
                        contents.rows = folders.map { PlaceRow(it.name, it.path, Place.Remote(it.path)) } + files.map { PlaceRow(it.name, it.path, media = it) }
                    }
                }
                is Place.Local -> contents.rows = withContext(Dispatchers.IO) {
                    val volumes = volumes(context)
                    // A phone with one storage has nothing to choose: straight into it.
                    val dir = place.path.ifEmpty { volumes.singleOrNull()?.root?.absolutePath }
                    if (dir == null) volumes.map { it.root.absolutePath }.map { PlaceRow(it, it, Place.Local(it)) }
                    else LocalFiles.list(File(dir), showHidden = false, SortOrder.NAME)
                        .filter { it.isDir || it.kind in kinds }
                        .map { e -> PlaceRow(e.name, e.path, if (e.isDir) Place.Local(e.path) else null, if (e.isDir) null else LocalMedia.of(e.file)) }
                }
                is Place.Git -> contents.rows =
                    if (place.repo.isEmpty()) a!!.c.github.repos().map { PlaceRow(it.fullName, it.fullName, Place.Git(it.fullName, it.defaultBranch), locked = it.private) }
                    else a!!.c.github.list(place.repo, place.path, place.branch).orEmpty()
                        .filter { it.dir || MediaTypes.kindOf(it.name) in kinds }
                        .map { PlaceRow(it.name, it.path, if (it.dir) place.copy(path = it.path) else null) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            contents.rows = null
            contents.error = ErrorText.of(e)
        }
    }
    return contents
}

/**
 * The one folder browser inside dialogs (B2, this phone, GitHub): ".." goes up as far as [floor],
 * a folder is entered with [onPlace], a file is handed to [onPick].
 */
@UnstableApi
@Composable
fun PlaceList(
    place: Place, floor: Place, contents: PlaceContents, onPlace: (Place) -> Unit, modifier: Modifier = Modifier,
    volumes: (android.content.Context) -> List<Volume> = StorageAccess::volumes, onPick: (PlaceRow) -> Unit = {},
) {
    if (place == Place.Top) {
        LazyColumn(modifier) {
            item { FolderRow(Roots.path(Roots.REMOTE), { onPlace(Place.Remote()) }, Icons.Filled.Cloud) }
            item { FolderRow(Roots.path(Roots.LOCAL), { onPlace(Place.Local()) }, Icons.Filled.Storage) }
            item { FolderRow(Roots.path(Roots.GIT), { onPlace(Place.Git()) }, gitIcon()) }
        }
        return
    }
    val context = LocalContext.current
    val up = { onPlace(place.parent(volumes(context).map { it.root.absolutePath })) }
    if (place != floor) BackHandler { up() }
    LazyColumn(modifier) {
        if (place != floor) item { FolderRow("..", up, Icons.Filled.ArrowUpward) }
        val rows = contents.rows
        val error = contents.error
        when {
            error != null -> item { ErrorBanner(error) { contents.reload++ } }
            rows == null -> item { Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) } }
            else -> items(rows, key = { it.path }) { r ->
                val media = r.media
                val folder = r.folder
                when {
                    media != null -> FileRow(media, onClick = { onPick(r) })
                    folder != null -> FolderRow(r.name, { onPlace(folder) }, when {
                        r.locked -> Icons.Filled.Lock
                        place is Place.Git && place.repo.isEmpty() -> gitIcon()
                        else -> Icons.Filled.Folder
                    })
                    else -> FolderRow(r.name, { onPick(r) }, MediaTypes.kindOf(r.name).let { if (it == MediaKind.OTHER) DocLang.of(r.name).icon() else it.icon() })
                }
            }
        }
    }
}

/**
 * Choosing one file of [kinds] from B2, this phone or GitHub, or only from under [floor]. It opens
 * in [place] and tells every move with [onPlace], so the next time can start in the same folder.
 */
@UnstableApi
@Composable
fun FilePickerDialog(
    a: Actions, place: Place, kinds: Set<MediaKind>, onPlace: (Place) -> Unit, onDismiss: () -> Unit,
    floor: Place = Place.Top, onPick: (Place, PlaceRow) -> Unit,
) {
    // Above the floor there is nothing to choose from.
    val go = { next: Place -> onPlace(if (next == Place.Top) floor else next) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { place.title?.let { PathTitle(it) } ?: DialogTitle(Icons.Filled.FolderOpen) },
        text = {
            Box(Modifier.fillMaxWidth().height(400.dp)) {
                val body = @Composable {
                    val contents = rememberPlaceContents(a, place, kinds)
                    PlaceList(place, floor, contents, go) { onPick(place, it) }
                }
                if (place is Place.Local) {
                    if (floor == Place.Top) BackHandler { onPlace(Place.Top) }
                    StorageGate { body() }
                } else body()
            }
        },
        confirmButton = {},
        dismissButton = { CancelButton(onDismiss) },
    )
}

/**
 * Choosing a folder of this phone, over the whole screen: the same list, with the symbols for a new
 * folder and for taking the folder shown. It opens in [start] and can go up to the top of every
 * storage, whatever local:// starts at.
 */
@UnstableApi
@Composable
fun FolderPicker(start: String?, onPick: (File) -> Unit) {
    StorageGate {
        val context = LocalContext.current
        val devices = remember { StorageAccess.devices(context) }
        val tops = remember { devices.map { it.root.absolutePath } }
        // One storage has no list above it: its top folder is the top.
        fun at(p: Place): Place = if (p == Place.Top || (p is Place.Local && p.path == tops.singleOrNull())) Place.Local() else p
        var place by remember {
            mutableStateOf(at(Place.Local(start?.takeIf { s -> File(s).isDirectory && tops.any { File(s).startsWith(it) } }.orEmpty())))
        }
        val dir = (place as Place.Local).path.ifEmpty { tops.singleOrNull() }?.let(::File)
        var naming by remember { mutableStateOf(false) }
        val contents = rememberPlaceContents(null, place, emptySet()) { devices }
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
            ToolRow(title = { PathTitle(dir?.let { SaveFolder.label(android.net.Uri.fromFile(it)) } ?: Roots.path(Roots.LOCAL)) }) {
                if (dir != null) {
                    IconButton(onClick = { naming = true }) { Icon(Icons.Filled.CreateNewFolder, "New folder") }
                    IconButton(onClick = { onPick(dir) }) { Icon(Icons.Filled.Check, "Choose this folder") }
                }
            }
            PlaceList(place, Place.Local(), contents, { place = at(it) }, Modifier.weight(1f), volumes = { devices })
        }
        if (naming && dir != null) NameDialog(Icons.Filled.CreateNewFolder, "", onDismiss = { naming = false }, valid = { it.isNotBlank() && '/' !in it }) { name ->
            naming = false
            val made = File(dir, name)
            if (made.mkdirs() || made.isDirectory) place = Place.Local(made.path) else contents.error = "The folder cannot be made here"
        }
    }
}
