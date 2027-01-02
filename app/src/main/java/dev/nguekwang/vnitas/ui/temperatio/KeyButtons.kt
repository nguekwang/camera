package dev.nguekwang.vnitas.ui.temperatio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.nguekwang.vnitas.R
import dev.nguekwang.vnitas.ui.common.FillButton

/** The web pages where the keys are made (both ask to sign in first). */
object KeyPages {
    /** Backblaze's Application Keys. */
    const val B2 = "https://secure.backblaze.com/app_keys.htm"

    /** GitHub's form for a new fine-grained personal access token. */
    const val GITHUB = "https://github.com/settings/personal-access-tokens/new"
}

/**
 * The two buttons under a key's fields: Connect (save and test) and the web page where the key is
 * made ([keyPage], opened in the browser), side by side, the same width and color, together as
 * wide as the fields. Shared by the B2 key and the GitHub token.
 * [middle] goes between them (B2's sync). Symbols only, with no text label on them (AGENTS.md).
 */
@Composable
fun KeyButtons(
    keyPage: String,
    keyPageDescription: String,
    testing: Boolean,
    connectDescription: String,
    onFailure: (String) -> Unit,
    onConnect: () -> Unit,
    middle: @Composable RowScope.() -> Unit = {},
) {
    val browser = LocalUriHandler.current
    val noBrowser = stringResource(R.string.no_browsers)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        // Not disabled while testing (Material would make it see-through): a second tap does nothing.
        FillButton(onClick = { if (!testing) onConnect() }, modifier = Modifier.weight(1f)) {
            if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Icon(Icons.Filled.CloudSync, connectDescription, Modifier.size(18.dp))
        }
        middle()
        // openUri throws when the phone has no browser.
        FillButton(onClick = { runCatching { browser.openUri(keyPage) }.onFailure { onFailure(noBrowser) } }, modifier = Modifier.weight(1f)) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, keyPageDescription, Modifier.size(18.dp))
        }
    }
}
