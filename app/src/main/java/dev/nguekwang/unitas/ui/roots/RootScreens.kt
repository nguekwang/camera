package dev.nguekwang.unitas.ui.roots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Source
import androidx.compose.material3.CircularProgressIndicator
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
import android.net.Uri
import dev.nguekwang.unitas.core.ErrorText
import dev.nguekwang.unitas.data.api.GhEntry
import dev.nguekwang.unitas.data.api.GhRepo
import dev.nguekwang.unitas.studio.DocLang
import dev.nguekwang.unitas.studio.DocLinks
import dev.nguekwang.unitas.studio.icon
import dev.nguekwang.unitas.studio.DocStore
import dev.nguekwang.unitas.studio.docRoute
import dev.nguekwang.unitas.studio.takeGitHubDoc
import dev.nguekwang.unitas.ui.Actions
import dev.nguekwang.unitas.ui.common.EmptyState
import dev.nguekwang.unitas.ui.common.ErrorBanner
import dev.nguekwang.unitas.ui.common.FolderRow
import dev.nguekwang.unitas.ui.common.PathTitle
import dev.nguekwang.unitas.ui.common.ToolRow

/**
 * The top of every folder: "/" holds remote (the storage reached over the network: B2 and GitHub)
 * and local (this phone's own storage, all of it, like a files app). Inside, the app treats them
 * the same way; only the top splits them.
 */
object Roots {
    const val REMOTE = "remote"
    const val LOCAL = "local"
    const val B2 = "b2"
    const val GITHUB = "github"

    /** The path shown on the left of the row of symbols: "/" and the parts that are not empty. */
    fun path(vararg parts: String): String = "/" + parts.map { it.trim('/') }.filter { it.isNotEmpty() }.joinToString("/")

    fun b2Route(path: String = "") = "browse?path=" + Uri.encode(path)

    fun gitHubRoute(repo: String = "", branch: String = "", path: String = "") =
        "github?repo=${Uri.encode(repo)}&branch=${Uri.encode(branch)}&path=${Uri.encode(path)}"
}

/** "/": remote and local. */
@Composable
fun RootScreen(a: Actions) {
    Column(Modifier.fillMaxSize()) {
        ToolRow(title = { PathTitle(Roots.path()) }) {}
        FolderRow(Roots.REMOTE, onClick = { a.nav.navigate("remote") }, icon = Icons.Filled.Public)
        FolderRow(Roots.LOCAL, onClick = { a.nav.navigate("local") }, icon = Icons.Filled.PhoneAndroid)
    }
}

/** "/remote": B2 and GitHub. */
@Composable
fun RemoteScreen(a: Actions) {
    Column(Modifier.fillMaxSize()) {
        ToolRow(title = { PathTitle(Roots.path(Roots.REMOTE)) }) {}
        FolderRow(Roots.B2, onClick = { a.nav.navigate(Roots.b2Route()) }, icon = Icons.Filled.Cloud)
        FolderRow(Roots.GITHUB, onClick = { a.nav.navigate(Roots.gitHubRoute()) }, icon = Icons.Filled.Source)
    }
}

/**
 * "/remote/github": the repositories the GitHub token can write to, then their folders on the
 * default branch. A file opens in the officina document editor, linked to GitHub the same way
 * as a document made there (sent back with the cloud symbol).
 */
@Composable
fun GitHubScreen(a: Actions, repo: String, branch: String, path: String) {
    val context = LocalContext.current
    val hasToken = remember { a.c.ghToken.hasStored() }
    var repos by remember { mutableStateOf<List<GhRepo>?>(null) }
    var entries by remember { mutableStateOf<List<GhEntry>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(repo, path, reload) {
        if (!hasToken) return@LaunchedEffect
        error = null
        runCatching {
            if (repo.isEmpty()) repos = a.c.github.repos()
            else entries = a.c.github.list(repo, path, branch.ifEmpty { null }).orEmpty()
        }.onFailure { error = ErrorText.of(it) }
    }

    fun open(e: GhEntry) {
        if (busy) return
        busy = true
        a.run {
            try {
                val name = takeGitHubDoc(a.c.github, DocStore(context), DocLinks(context), repo, branch, e.path)
                a.nav.navigate(docRoute(name))
            } finally {
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ToolRow(title = { PathTitle(Roots.path(Roots.REMOTE, Roots.GITHUB, repo, path)) }) {}
        when {
            // No token yet: the GitHub section of temperatio connects one.
            !hasToken -> EmptyState(Icons.Filled.Source)
            error != null -> ErrorBanner(error!!) { reload++ }
            repo.isEmpty() -> repos?.let { list ->
                if (list.isEmpty()) EmptyState(Icons.Filled.FolderOpen)
                else LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it.fullName }) { r ->
                        FolderRow(r.fullName, icon = if (r.private) Icons.Filled.Lock else Icons.Filled.Source,
                            onClick = { a.nav.navigate(Roots.gitHubRoute(r.fullName, r.defaultBranch)) })
                    }
                }
            } ?: Loading()
            else -> entries?.let { list ->
                if (list.isEmpty()) EmptyState(Icons.Filled.FolderOpen)
                else LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it.path }) { e ->
                        if (e.dir) FolderRow(e.name, onClick = { a.nav.navigate(Roots.gitHubRoute(repo, branch, e.path)) })
                        else FolderRow(e.name, icon = DocLang.of(e.name).icon(), dim = busy, onClick = { open(e) })
                    }
                }
            } ?: Loading()
        }
    }
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) }
}
