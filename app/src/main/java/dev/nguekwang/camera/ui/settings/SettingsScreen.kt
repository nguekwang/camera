package dev.nguekwang.camera.ui.settings

import dev.nguekwang.camera.ui.common.icon
import dev.nguekwang.camera.ui.common.CancelButton
import dev.nguekwang.camera.ui.common.OkButton
import dev.nguekwang.camera.ui.common.DialogTitle
import dev.nguekwang.camera.ui.common.InfoLine
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import coil3.SingletonImageLoader
import android.content.Intent
import androidx.compose.ui.res.stringResource
import dev.nguekwang.camera.BuildConfig
import dev.nguekwang.camera.FolderPickActivity
import dev.nguekwang.camera.R
import dev.nguekwang.camera.SaveFolder
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.nguekwang.camera.core.ErrorText
import dev.nguekwang.camera.core.Format
import dev.nguekwang.camera.data.settings.AppSettings
import dev.nguekwang.camera.data.settings.B2Secret
import dev.nguekwang.camera.data.api.B2Direct
import dev.nguekwang.camera.data.work.WorkScheduler
import dev.nguekwang.camera.playback.AudioOutputMonitor
import dev.nguekwang.camera.ui.Actions
import dev.nguekwang.camera.ui.common.SectionDivider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun SettingsScreen(a: Actions) {
    val s by a.c.settings.flow.collectAsState(initial = AppSettings())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var keyId by remember { mutableStateOf("") }
    var appKey by remember { mutableStateOf("") }
    var bucket by remember { mutableStateOf("") }
    var testResult by remember { mutableStateOf<TestResult?>(null) }
    var testing by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var cacheInfo by remember { mutableStateOf("") }
    LaunchedEffect(s.bucket) {
        if (bucket.isEmpty()) bucket = s.bucket
    }
    LaunchedEffect(Unit) {
        val stored = withContext(Dispatchers.IO) { a.c.secrets.get() }
        // The keyID is not secret (it is like a user name); the applicationKey is never shown again.
        keyId = stored?.keyId.orEmpty()
        appKey = if (stored != null) TOKEN_MASK else ""
    }

    suspend fun refreshCacheInfo() {
        val img = withContext(Dispatchers.IO) { File(context.cacheDir, "image_cache").walkTopDown().filter { it.isFile }.sumOf { it.length() } }
        val vth = withContext(Dispatchers.IO) { a.c.videoThumbDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
        cacheInfo = Format.size(a.c.mediaCacheEvictor.sizeBytes + img + vth)
    }
    LaunchedEffect(Unit) { refreshCacheInfo() }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            dev.nguekwang.camera.ui.home.HomePanel(a)
            SectionDivider()
            Column(Modifier.padding(horizontal = 16.dp)) {
                OutlinedTextField(
                    value = keyId, onValueChange = { keyId = it.trim() }, singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Badge, "B2 keyID") }, placeholder = { Text("keyID") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                OutlinedTextField(
                    value = appKey, onValueChange = { appKey = it.trim() }, singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Key, "B2 applicationKey") }, placeholder = { Text("applicationKey") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                OutlinedTextField(
                    value = bucket, onValueChange = { bucket = it.trim() }, singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Inventory2, "Bucket") }, placeholder = { Text("bucket") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(enabled = !testing, onClick = {
                        if (keyId.isBlank() || appKey.isBlank() || bucket.isBlank()) {
                            testResult = TestResult.Failed("Enter the keyID, applicationKey and bucket")
                            return@Button
                        }
                        testing = true
                        scope.launch {
                            val changed = s.bucket != bucket
                            a.c.settings.setBucket(bucket)
                            withContext(Dispatchers.IO) {
                                val key = if (appKey == TOKEN_MASK) a.c.secrets.get()?.appKey.orEmpty() else appKey
                                a.c.secrets.set(B2Secret(keyId, key))
                                if (changed) a.c.mediaCache.keys.toList().forEach { k -> runCatching { a.c.mediaCache.removeResource(k) } }
                            }
                            appKey = TOKEN_MASK
                            a.c.resetConnection()
                            testResult = try {
                                val info = a.c.api().info()
                                a.c.downloadAuth.current(forceRefresh = true)
                                TestResult.Ok(info)
                            } catch (e: Exception) {
                                TestResult.Failed(ErrorText.of(e))
                            }
                            testing = false
                        }
                    }) {
                        if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Filled.CloudSync, "Save and test connection")
                    }
                }
                // Commands to paste into the PC's terminal; they show the keys the PC already has.
                Row(Modifier.padding(top = 8.dp)) {
                    CopyCommandButton("B2 key cmd", CredentialCommands.B2)
                }
                when (val r = testResult) {
                    is TestResult.Ok -> Column(Modifier.padding(top = 8.dp)) {
                        InfoLine(Icons.Filled.CheckCircle, r.info.bucket, "Connected. Bucket")
                        InfoLine(if (r.info.role == "write") Icons.Filled.Edit else Icons.Filled.Visibility, "", if (r.info.role == "write") "Read and write" else "Read only")
                        if (r.info.downloadHost.isNotEmpty()) InfoLine(Icons.Filled.Dns, r.info.downloadHost, "Download host")
                    }
                    // The reason stays as text: the warning sign alone would not say how to fix it.
                    is TestResult.Failed -> InfoLine(Icons.Filled.Warning, r.reason, "Could not connect", MaterialTheme.colorScheme.error)
                    null -> {}
                }
            }

            // GitHub, for documents (Markdown and program sources); the B2 key above is for media.
            SectionDivider()
            GitHubSettings(a)

            SectionDivider()
            ListItem(
                modifier = Modifier.clickable { confirmClear = true },
                leadingContent = { Icon(Icons.Filled.DeleteSweep, "Clear cache") },
                headlineContent = { Text(cacheInfo) },
            )


            // The camera's folders: the save folder for events and the screenshot folder.
            SectionDivider()
            var shown by remember { mutableStateOf(0) }
            // Read again when coming back from Android's folder picker.
            LifecycleResumeEffect(Unit) { shown++; onPauseOrDispose {} }
            listOf(
                Triple(SaveFolder.ROOT, Icons.Filled.CreateNewFolder, R.string.save_folder),
                Triple(SaveFolder.SCREENSHOTS, Icons.Filled.Screenshot, R.string.screenshots),
            ).forEach { (key, icon, description) ->
                val label = remember(shown) { SaveFolder(context, key).uri?.let(SaveFolder::label) }
                ListItem(
                    modifier = Modifier.clickable {
                        context.startActivity(Intent(context, FolderPickActivity::class.java).putExtra(FolderPickActivity.KEY, key))
                    },
                    leadingContent = { Icon(icon, stringResource(description)) },
                    headlineContent = { Text(label ?: "\u2014") },
                )
            }

            SectionDivider()
            ListItem(headlineContent = { Text("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") })
        }
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { DialogTitle(Icons.Filled.DeleteSweep, cacheInfo) },
        confirmButton = {
            OkButton({
                confirmClear = false
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val cache = a.c.mediaCache
                        cache.keys.toList().forEach { k -> runCatching { cache.removeResource(k) } }
                        SingletonImageLoader.get(context).let { it.diskCache?.clear(); it.memoryCache?.clear() }
                        a.c.videoThumbDir.listFiles()?.forEach { it.delete() }
                    }
                    refreshCacheInfo()
                }
            })
        },
        dismissButton = { CancelButton { confirmClear = false } },
    )
}

internal const val TOKEN_MASK = "********"

private sealed interface TestResult {
    data class Ok(val info: dev.nguekwang.camera.data.api.InfoDto) : TestResult
    data class Failed(val reason: String) : TestResult
}


private tailrec fun android.content.Context.activity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.activity()
    else -> null
}
