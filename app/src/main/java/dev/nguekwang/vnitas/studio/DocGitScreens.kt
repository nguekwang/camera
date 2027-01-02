package dev.nguekwang.vnitas.studio

import dev.nguekwang.vnitas.ui.common.AppAlertDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.nguekwang.vnitas.data.api.GitHub
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.CancelButton
import dev.nguekwang.vnitas.ui.common.DialogTitle
import dev.nguekwang.vnitas.ui.common.FolderRow
import dev.nguekwang.vnitas.ui.common.OkButton
import dev.nguekwang.vnitas.ui.files.Place
import dev.nguekwang.vnitas.ui.files.PlaceList
import dev.nguekwang.vnitas.ui.files.rememberPlaceContents
import dev.nguekwang.vnitas.core.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A new document, in two steps. First where it goes: this phone only, or one of the repositories
 * the GitHub token can write to. Then, for a repository, the folder (browsed on GitHub; an
 * existing file there opens as it is), and for both the file name and its kind.
 * [onDone] gets the name of the new document on the phone.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun NewDocDialog(a: Actions, store: DocStore, links: DocLinks, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val gh = a.c.github
    val hasToken = remember { a.c.ghToken.hasStored() }
    // Step 1 is skipped without a token: there is only the phone to choose.
    var step by remember { mutableStateOf(if (hasToken) 1 else 2) }
    // The list of repositories, then a folder of the chosen one; null for this phone only.
    var place by remember { mutableStateOf<Place.Git?>(Place.Git()) }
    var name by remember { mutableStateOf("") }
    var ext by remember { mutableStateOf(DocLang.NEW.first()) }
    var busy by remember { mutableStateOf(false) }

    val contents = place?.takeIf { hasToken }?.let { rememberPlaceContents(a, it, MediaKind.entries.toSet()) }

    fun openExisting(r: Place.Git, path: String) {
        if (busy) return
        busy = true
        a.run {
            try {
                onDone(takeGitHubDoc(gh, store, links, r.repo, r.branch, path))
            } finally {
                busy = false
            }
        }
    }

    fun create() {
        val file = name.trim() + "." + ext
        if (!DocStore.valid(file) || name.isBlank()) return a.message("\u26A0")
        val r = place?.takeIf { it.repo.isNotEmpty() }
        if (r != null && contents?.rows.orEmpty().any { it.name == file }) return a.message("\u26A0 $file")
        val local = uniqueDocName(store, file)
        if (!store.create(local)) return a.message("\u26A0")
        if (r != null) links.set(local, DocLink(r.repo, if (r.path.isEmpty()) file else "${r.path}/$file", r.branch))
        onDone(local)
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Filled.Source, place?.takeIf { step == 2 && it.repo.isNotEmpty() }?.let { it.repo.substringAfter('/') + "/" + it.path }) },
        text = {
            Column {
                if (step == 1) {
                    // Step 1: where the document goes.
                    FolderRow("", { place = null; step = 2 }, Icons.Filled.PhoneAndroid)
                    PlaceList(Place.Git(), Place.Git(), contents!!, { place = it as Place.Git; step = 2 }, Modifier.heightIn(max = 360.dp))
                } else {
                    // Step 2: the folder (for a repository), the name and the kind.
                    val r = place?.takeIf { it.repo.isNotEmpty() }
                    if (r != null && contents != null) {
                        PlaceList(r, r.copy(path = ""), contents, { place = it as Place.Git }, Modifier.heightIn(max = 240.dp)) { openExisting(r, it.path) }
                        Spacer(Modifier.height(16.dp))
                    }
                    OutlinedTextField(
                        value = name, onValueChange = { name = it.replace("/", "") }, singleLine = true,
                        suffix = { Text(".$ext", fontFamily = FontFamily.Monospace) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // The extension is the one place words are needed: it is what the file is.
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DocLang.NEW.forEach { e ->
                            FilterChip(selected = ext == e, onClick = { ext = e }, label = { Text(".$e", fontFamily = FontFamily.Monospace) }, shape = androidx.compose.foundation.shape.RoundedCornerShape(percent = 50))
                        }
                    }
                }
            }
        },
        confirmButton = { if (step == 2) OkButton(enabled = name.isNotBlank() && !busy, onClick = ::create) },
        dismissButton = {
            Row {
                if (step == 2 && hasToken) IconButton(onClick = { place = Place.Git(); step = 1 }) { Icon(Icons.Filled.ArrowUpward, "Back") }
                CancelButton(onDismiss)
            }
        },
    )
}

private class GitHubMissing : Exception()

/**
 * The phone's copy of [path] in [repo]: the document already linked to it, or a new one taken from
 * [branch] and linked to it. Returns its name among the documents. Used by the new-document dialog
 * and by the GitHub folders under remote.
 */
suspend fun takeGitHubDoc(gh: GitHub, store: DocStore, links: DocLinks, repo: String, branch: String, path: String): String {
    withContext(Dispatchers.IO) { links.all().entries.firstOrNull { it.value.repo == repo && it.value.path == path && store.open(it.key) != null } }
        ?.let { return it.key }
    val f = gh.file(repo, path, branch) ?: throw GitHubMissing()
    return withContext(Dispatchers.IO) {
        val name = path.substringAfterLast('/')
        val n = uniqueDocName(store, name.takeIf { DocStore.valid(it) } ?: DocStore.defaultName(name.substringAfterLast('.', "txt")))
        if (!store.create(n, f.text)) throw GitHubMissing()
        links.set(n, DocLink(repo, path, branch, known = listOf(f.sha)))
        n
    }
}

fun uniqueDocName(store: DocStore, name: String): String {
    if (!java.io.File(store.root, name).exists()) return name
    val base = name.substringBeforeLast('.', name)
    val ext = if ('.' in name) "." + name.substringAfterLast('.') else ""
    return generateSequence(2) { it + 1 }.map { "$base $it$ext" }.first { !java.io.File(store.root, it).exists() }
}

/**
 * Sending a document to GitHub, from the list or the editor: the symbol shows a spinner while it
 * runs, and when GitHub's copy changed elsewhere, asks whether to send this one over it or take
 * GitHub's into the phone.
 */
class DocSender(private val a: Actions, private val git: DocGit, private val store: DocStore) {
    var busy by mutableStateOf<String?>(null)
    private var changed by mutableStateOf<Pair<String, String>?>(null) // name to GitHub's text
    var onTaken: (String, String) -> Unit = { _, _ -> }

    fun send(name: String, overwrite: Boolean = false) {
        if (busy != null) return
        busy = name
        a.run {
            try {
                val text = withContext(Dispatchers.IO) { store.read(name) } ?: return@run a.message("\u26A0")
                when (val r = git.send(name, text, overwrite)) {
                    // Sent: nothing is shown (AGENTS.md: report only failures).
                    is SendResult.Sent -> Unit
                    is SendResult.Changed -> changed = name to r.theirs
                }
            } finally {
                busy = null
            }
        }
    }

    @Composable
    fun Dialogs() {
        changed?.let { (name, theirs) ->
            AppAlertDialog(
                onDismissRequest = { changed = null },
                title = { DialogTitle(Icons.Filled.Sync, name) },
                text = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Send this phone's text over GitHub's.
                        IconButton(onClick = { changed = null; send(name, overwrite = true) }) { Icon(Icons.Filled.CloudUpload, "Send this over GitHub's copy") }
                        // Take GitHub's text into the phone.
                        IconButton(onClick = {
                            changed = null
                            a.run {
                                withContext(Dispatchers.IO) { store.write(name, theirs) }
                                git.markSeen(name, theirs)
                                onTaken(name, theirs)
                            }
                        }) { Icon(Icons.Filled.CloudDownload, "Take GitHub's copy") }
                    }
                },
                confirmButton = {},
                dismissButton = { CancelButton { changed = null } },
            )
        }
    }
}

/** One sender for the app, so that a send started in the editor finishes (and asks) after leaving it. */
private val senders = java.util.WeakHashMap<Actions, DocSender>()

@Composable
fun rememberDocSender(a: Actions, store: DocStore, links: DocLinks): DocSender =
    remember(a) { synchronized(senders) { senders.getOrPut(a) { DocSender(a, DocGit(a.c.github, links), store) } } }

/** The symbol of a document that goes to GitHub, and the send button for it. */
@Composable
fun SendButton(sender: DocSender, name: String, before: (() -> Unit) -> Unit = { it() }) {
    if (sender.busy == name) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
    } else {
        IconButton(onClick = { before { sender.send(name) } }) { Icon(Icons.Filled.CloudUpload, "Send to GitHub") }
    }
}
