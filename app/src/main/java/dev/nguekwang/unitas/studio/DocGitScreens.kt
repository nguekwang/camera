package dev.nguekwang.unitas.studio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nguekwang.unitas.core.ErrorText
import dev.nguekwang.unitas.data.api.GhEntry
import dev.nguekwang.unitas.data.api.GitHub
import dev.nguekwang.unitas.data.api.GhRepo
import dev.nguekwang.unitas.ui.Actions
import dev.nguekwang.unitas.ui.common.CancelButton
import dev.nguekwang.unitas.ui.common.DialogTitle
import dev.nguekwang.unitas.ui.common.OkButton
import dev.nguekwang.unitas.ui.theme.DarkGray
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
    var repo by remember { mutableStateOf<GhRepo?>(null) }
    var repos by remember { mutableStateOf<List<GhRepo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var path by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<GhEntry>?>(null) }
    var name by remember { mutableStateOf("") }
    var ext by remember { mutableStateOf(DocLang.NEW.first()) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(step) {
        if (step == 1 && repos == null) {
            runCatching { gh.repos() }.onSuccess { repos = it }.onFailure { error = ErrorText.of(it) }
        }
    }
    LaunchedEffect(repo, path) {
        val r = repo ?: return@LaunchedEffect
        entries = null
        runCatching { gh.list(r.fullName, path, r.defaultBranch).orEmpty() }
            .onSuccess { entries = it }.onFailure { error = ErrorText.of(it) }
    }

    fun openExisting(r: GhRepo, e: GhEntry) {
        busy = true
        a.run {
            try {
                onDone(takeGitHubDoc(gh, store, links, r.fullName, r.defaultBranch, e.path))
            } finally {
                busy = false
            }
        }
    }

    fun create() {
        val file = name.trim() + "." + ext
        if (!DocStore.valid(file) || name.isBlank()) return a.message("\u26A0")
        val r = repo
        if (r != null && entries.orEmpty().any { it.name == file }) return a.message("\u26A0 $file")
        val local = uniqueDocName(store, file)
        if (!store.create(local)) return a.message("\u26A0")
        if (r != null) links.set(local, DocLink(r.fullName, if (path.isEmpty()) file else "$path/$file", r.defaultBranch))
        onDone(local)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Filled.Source, if (step == 2 && repo != null) repo!!.fullName.substringAfter('/') + "/" + path else null) },
        text = {
            Column {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (step == 1) {
                    // Step 1: where the document goes.
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        item {
                            ChoiceRow(Icons.Filled.PhoneAndroid, null) { repo = null; step = 2 }
                        }
                        val list = repos
                        if (list == null && error == null) item { Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) } }
                        items(list.orEmpty(), key = { it.fullName }) { r ->
                            ChoiceRow(if (r.private) Icons.Filled.Lock else Icons.Filled.Source, r.fullName) {
                                repo = r; path = ""; error = null; step = 2
                            }
                        }
                    }
                } else {
                    // Step 2: the folder (for a repository), the name and the kind.
                    val r = repo
                    if (r != null) {
                        LazyColumn(Modifier.heightIn(max = 240.dp)) {
                            if (path.isNotEmpty()) item {
                                ChoiceRow(Icons.Filled.ArrowUpward, "..") { path = path.substringBeforeLast('/', "") }
                            }
                            val list = entries
                            if (list == null && error == null) item { Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) } }
                            items(list.orEmpty(), key = { it.path }) { e ->
                                if (e.dir) ChoiceRow(Icons.Filled.Folder, e.name) { path = e.path }
                                else ChoiceRow(DocLang.of(e.name).icon(), e.name, dim = true) { if (!busy) openExisting(r, e) }
                            }
                        }
                        HorizontalDivider(color = DarkGray, modifier = Modifier.padding(vertical = 8.dp))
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
                            FilterChip(selected = ext == e, onClick = { ext = e }, label = { Text(".$e", fontFamily = FontFamily.Monospace) })
                        }
                    }
                }
            }
        },
        confirmButton = { if (step == 2) OkButton(enabled = name.isNotBlank() && !busy, onClick = ::create) },
        dismissButton = {
            Row {
                if (step == 2 && hasToken) IconButton(onClick = { step = 1; error = null }) { Icon(Icons.Filled.ArrowUpward, "Back") }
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

@Composable
private fun ChoiceRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String?, dim: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, tint = if (dim) DarkGray else MaterialTheme.colorScheme.onSurface)
        if (label != null) Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp),
            color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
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
                    is SendResult.Sent -> a.message(if (r.pull > 0) "\u2713 #${r.pull}" else "\u2713")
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
            AlertDialog(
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
