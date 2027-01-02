package dev.nguekwang.vnitas.ui.roots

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
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Storage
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import dev.nguekwang.vnitas.R
import android.net.Uri
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.data.api.GhEntry
import dev.nguekwang.vnitas.data.api.GhRepo
import dev.nguekwang.vnitas.studio.DocLang
import dev.nguekwang.vnitas.studio.DocLinks
import dev.nguekwang.vnitas.studio.icon
import dev.nguekwang.vnitas.studio.DocStore
import dev.nguekwang.vnitas.studio.docRoute
import dev.nguekwang.vnitas.studio.takeGitHubDoc
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.common.ErrorBanner
import dev.nguekwang.vnitas.ui.common.FolderRow
import dev.nguekwang.vnitas.ui.common.PathTitle
import dev.nguekwang.vnitas.ui.common.ToolRow

/**
 * The tops of every folder, written as pseudo URL schemes: git:// (GitHub), remote:// (B2)
 * and local:// (this phone's own storage, all of it, like a files app). Inside, the app treats
 * them the same way; only the scheme splits them. net:// is the channels and pages on the web
 * that things are saved from, to local:// or remote:// (owner, 2027-01-02).
 */
object Roots {
    const val GIT = "git"
    const val REMOTE = "remote"
    const val LOCAL = "local"
    const val NET = "net"

    /** The path shown on the left of the row of symbols: "git://owner/repo/a", "remote://a/b", "local://DCIM". */
    fun path(scheme: String, vararg parts: String): String =
        "$scheme://" + parts.map { it.trim('/') }.filter { it.isNotEmpty() }.joinToString("/")

    fun b2Route(path: String = "") = "browse?path=" + Uri.encode(path)

    fun gitHubRoute(repo: String = "", branch: String = "", path: String = "") =
        "github?repo=${Uri.encode(repo)}&branch=${Uri.encode(branch)}&path=${Uri.encode(path)}"
}

/** The top folders, remote://, local://, git:// and net://, at the top of every horrea sub tab. */
@Composable
fun RootEntries(a: Actions) {
    FolderRow(Roots.path(Roots.REMOTE), onClick = { a.nav.navigate(Roots.b2Route()) }, icon = Icons.Filled.Cloud)
    FolderRow(Roots.path(Roots.LOCAL), onClick = { a.nav.navigate("local") }, icon = Icons.Filled.Storage)
    FolderRow(Roots.path(Roots.GIT), onClick = { a.nav.navigate(Roots.gitHubRoute()) }, icon = gitIcon())
    FolderRow(Roots.path(Roots.NET), onClick = { a.nav.navigate("net") }, icon = Icons.Filled.Public)
}

/**
 * git://: the repositories the GitHub token can write to, then their folders on the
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
        ToolRow(title = { PathTitle(Roots.path(Roots.GIT, repo, path)) }) {}
        when {
            // No token yet: the GitHub section of temperatio connects one.
            !hasToken -> EmptyState(gitIcon())
            error != null -> ErrorBanner(error!!) { reload++ }
            repo.isEmpty() -> repos?.let { list ->
                if (list.isEmpty()) EmptyState(Icons.Filled.FolderOpen)
                else LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it.fullName }) { r ->
                        FolderRow(r.fullName, icon = if (r.private) Icons.Filled.Lock else gitIcon(),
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

/** The branch mark of git:// (res/drawable/ic_git_branch.xml). */
@Composable
fun gitIcon(): ImageVector = ImageVector.vectorResource(R.drawable.ic_git_branch)

@Composable
private fun Loading() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) }
}
