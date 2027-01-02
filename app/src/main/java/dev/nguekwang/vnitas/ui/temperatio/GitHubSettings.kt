package dev.nguekwang.vnitas.ui.temperatio

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import dev.nguekwang.vnitas.ui.common.KeyField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.data.api.GitHub
import dev.nguekwang.vnitas.data.local.AppHistory
import dev.nguekwang.vnitas.data.local.HistoryEntry
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.GroupFrame
import dev.nguekwang.vnitas.ui.common.GroupLine
import dev.nguekwang.vnitas.ui.common.InfoLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The GitHub token, for documents (pictures, movies and sound use the B2 key above). A
 * fine-grained token with Contents and Pull requests set to read and write, for the repositories
 * that documents go to. Saved encrypted like the B2 key and never shown again; the check button
 * saves it and shows whose token it is.
 * A new token pasted over it replaces it (there is no delete button, like the B2 key).
 */
@Composable
internal fun GitHubSettings(a: Actions, f: GitHubForm, scope: CoroutineScope) {
    LaunchedEffect(Unit) {
        if (f.loaded) return@LaunchedEffect
        if (withContext(Dispatchers.IO) { a.c.ghToken.hasStored() }) {
            f.token = TOKEN_MASK
            // Whose token it is, as of the last time it worked.
            f.user = runCatching { a.c.history.of(AppHistory.GITHUB) }.getOrNull()?.firstOrNull { it.ok }?.account.orEmpty()
        }
        f.loaded = true
    }

    GroupFrame {
        GroupLine(Icons.Filled.Code, "GitHub", f.user.ifEmpty { "\u2014" })
        KeyField(f.token, { f.token = it }, Icons.Filled.Key, "GitHub token", "github_pat_", secret = true)
        // Connect and the token's web page side by side, the same as the B2 key's.
        KeyButtons(KeyPages.GITHUB, "Open the GitHub token page", f.testing, "Save and check the GitHub token", a::message, onConnect = {
            if (f.token.isBlank()) {
                f.result = false to ErrorText.of(GitHub.NoTokenException())
                return@KeyButtons
            }
            f.testing = true
            scope.launch {
                val (ok, text) = try {
                    if (f.token != TOKEN_MASK) withContext(Dispatchers.IO) { a.c.ghToken.set(f.token) }
                    f.token = TOKEN_MASK
                    true to a.c.github.login()
                } catch (e: Exception) {
                    false to ErrorText.of(e)
                }
                f.result = ok to text
                if (ok) f.user = text
                a.c.history.add(HistoryEntry(AppHistory.GITHUB, "connect", ok, account = text.takeIf { ok }, error = text.takeIf { !ok }))
                f.testing = false
            }
        })
        f.result?.let { (ok, text) ->
            if (ok) InfoLine(Icons.Filled.CheckCircle, text, "Connected. GitHub user")
            // The reason stays as text: the warning sign alone would not say how to fix it.
            else InfoLine(Icons.Filled.Warning, text, "Could not connect", MaterialTheme.colorScheme.error)
        }
    }
}

/** What the GitHub field holds, and how the last check ended. */
internal class GitHubForm {
    var loaded = false
    var user by mutableStateOf("")
    var token by mutableStateOf("")
    var testing by mutableStateOf(false)
    var result by mutableStateOf<Pair<Boolean, String>?>(null)
}
