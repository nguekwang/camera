package dev.nguekwang.media.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.KeyOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.nguekwang.media.core.ErrorText
import dev.nguekwang.media.ui.Actions
import dev.nguekwang.media.ui.common.CancelButton
import dev.nguekwang.media.ui.common.DialogTitle
import dev.nguekwang.media.ui.common.InfoLine
import dev.nguekwang.media.ui.common.OkButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The GitHub token, for documents (pictures, movies and sound use the B2 key above). A
 * fine-grained token with Contents and Pull requests set to read and write, for the repositories
 * that documents go to. Saved encrypted like the B2 key and never shown again; the check button
 * saves it and shows whose token it is.
 */
@Composable
fun GitHubSettings(a: Actions) {
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var confirmForget by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (withContext(Dispatchers.IO) { a.c.ghToken.hasStored() }) token = TOKEN_MASK
    }

    Column(Modifier.padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = token, onValueChange = { token = it.trim() }, singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Code, "GitHub token") }, placeholder = { Text("github_pat_") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = !testing && token.isNotBlank(), onClick = {
                testing = true
                scope.launch {
                    if (token != TOKEN_MASK) withContext(Dispatchers.IO) { a.c.ghToken.set(token) }
                    token = TOKEN_MASK
                    result = try {
                        true to a.c.github.login()
                    } catch (e: Exception) {
                        false to ErrorText.of(e)
                    }
                    testing = false
                }
            }) {
                if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Filled.CloudSync, "Save and check the GitHub token")
            }
            OutlinedButton(onClick = { confirmForget = true }, modifier = Modifier.padding(start = 8.dp)) {
                Icon(Icons.Filled.KeyOff, "Delete the GitHub token from this phone")
            }
        }
        when (val r = result) {
            null -> {}
            else -> if (r.first) InfoLine(Icons.Filled.CheckCircle, r.second, "Connected. GitHub user")
            // The reason stays as text: the warning sign alone would not say how to fix it.
            else InfoLine(Icons.Filled.Warning, r.second, "Could not connect", MaterialTheme.colorScheme.error)
        }
    }

    if (confirmForget) AlertDialog(
        onDismissRequest = { confirmForget = false },
        title = { DialogTitle(Icons.Filled.KeyOff) },
        confirmButton = {
            OkButton({
                confirmForget = false
                scope.launch {
                    withContext(Dispatchers.IO) { a.c.ghToken.forget() }
                    token = ""
                    result = null
                }
            })
        },
        dismissButton = { CancelButton { confirmForget = false } },
    )
}
