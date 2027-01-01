package dev.nguekwang.vnitas.ui.temperatio

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import dev.nguekwang.vnitas.ui.common.KeyField
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.data.api.GitHub
import dev.nguekwang.vnitas.data.local.AppHistory
import dev.nguekwang.vnitas.data.local.HistoryEntry
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.InfoLine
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
fun GitHubSettings(a: Actions) {
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    LaunchedEffect(Unit) {
        if (withContext(Dispatchers.IO) { a.c.ghToken.hasStored() }) token = TOKEN_MASK
    }

    Column(Modifier.padding(horizontal = 16.dp)) {
        KeyField(token, { token = it }, Icons.Filled.Code, "GitHub token", "github_pat_", secret = true)
        // Connect and Guide side by side, the same as the B2 key's.
        KeyButtons(Guides.GH, testing, "Save and check the GitHub token", onConnect = {
                if (token.isBlank()) {
                    result = false to ErrorText.of(GitHub.NoTokenException())
                    return@KeyButtons
                }
                testing = true
                scope.launch {
                    val (ok, text) = try {
                        if (token != TOKEN_MASK) withContext(Dispatchers.IO) { a.c.ghToken.set(token) }
                        token = TOKEN_MASK
                        true to a.c.github.login()
                    } catch (e: Exception) {
                        false to ErrorText.of(e)
                    }
                    result = ok to text
                    a.c.history.add(HistoryEntry(AppHistory.GITHUB, "connect", ok, account = text.takeIf { ok }, error = text.takeIf { !ok }))
                    testing = false
                }
        }, trailing = { HistoryButton(a.c.history, AppHistory.GITHUB) })
        when (val r = result) {
            null -> {}
            else -> if (r.first) InfoLine(Icons.Filled.CheckCircle, r.second, "Connected. GitHub user")
            // The reason stays as text: the warning sign alone would not say how to fix it.
            else InfoLine(Icons.Filled.Warning, r.second, "Could not connect", MaterialTheme.colorScheme.error)
        }
    }
}
