package dev.nguekwang.vnitas.ui.temperatio

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import dev.nguekwang.vnitas.ui.common.ConfirmDialog
import dev.nguekwang.vnitas.ui.common.KeyField
import dev.nguekwang.vnitas.ui.common.icon
import dev.nguekwang.vnitas.ui.common.InfoLine
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.draw.clip
import dev.nguekwang.vnitas.ui.theme.DarkGray
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import coil3.SingletonImageLoader
import android.content.Intent
import androidx.compose.ui.res.stringResource
import dev.nguekwang.vnitas.BuildConfig
import dev.nguekwang.vnitas.FolderPickActivity
import dev.nguekwang.vnitas.R
import dev.nguekwang.vnitas.SaveFolder
import dev.nguekwang.vnitas.SelfUpdate
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.Format
import dev.nguekwang.vnitas.data.settings.AppSettings
import dev.nguekwang.vnitas.data.settings.B2Secret
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.SectionDivider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun TemperatioScreen(a: Actions) {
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
            dev.nguekwang.vnitas.ui.home.HomePanel(a)
            SectionDivider()
            dev.nguekwang.vnitas.ui.files.StoragePanel(a)
            SectionDivider()
            Column(Modifier.padding(horizontal = 16.dp)) {
                KeyField(keyId, { keyId = it }, Icons.Filled.Badge, "B2 keyID", "keyID")
                KeyField(appKey, { appKey = it }, Icons.Filled.Key, "B2 applicationKey", "applicationKey", secret = true)
                KeyField(bucket, { bucket = it }, Icons.Filled.Inventory2, "Bucket", "bucket")
                // Connect and Guide side by side, as wide as the fields above.
                KeyButtons(Guides.B2, testing, "Save and test connection", onConnect = {
                        if (keyId.isBlank() || appKey.isBlank() || bucket.isBlank()) {
                            testResult = TestResult.Failed("Enter the keyID, applicationKey and bucket")
                            return@KeyButtons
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
                    })
                when (val r = testResult) {
                    is TestResult.Ok -> Column(Modifier.padding(top = 8.dp)) {
                        InfoLine(Icons.Filled.CheckCircle, r.info.bucket, "Connected. Bucket")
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
            val update by SelfUpdate.step.collectAsState()
            UpdateArea(update, SelfUpdate::updateNow)
        }
    }

    if (confirmClear) ConfirmDialog(Icons.Filled.DeleteSweep, cacheInfo, onDismiss = { confirmClear = false }) {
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
    }
}

/**
 * The app's version in a frame as wide as the fields above. A tap anywhere in it checks for an
 * update and installs it: a turning mark while that goes on, then "latest" or why it failed.
 */
@Composable
internal fun UpdateArea(update: SelfUpdate.Step?, onClick: () -> Unit) {
    val shape = OutlinedTextFieldDefaults.shape
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(shape).border(1.dp, DarkGray, shape).clickable(onClick = onClick)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        // A label, so centered; the reason of a failure is a sentence, so left-aligned (AGENTS.md).
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})${updateText(update)}", Modifier.weight(1f, fill = false))
            if (update?.turning == true) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }
        if (update is SelfUpdate.Step.Failed) InfoLine(Icons.Filled.Warning, update.reason, "Could not update", MaterialTheme.colorScheme.error)
    }
}

/** What follows the version after a tap on it. */
internal fun updateText(step: SelfUpdate.Step?): String = when (step) {
    null, SelfUpdate.Step.Checking, is SelfUpdate.Step.Failed -> ""
    SelfUpdate.Step.Latest -> " latest"
    is SelfUpdate.Step.Downloading -> " \u2192 v${step.version} ${step.percent}%"
    is SelfUpdate.Step.Waiting -> " \u2192 v${step.version} after playback or recording"
    is SelfUpdate.Step.Installing -> " \u2192 v${step.version}"
}

internal const val TOKEN_MASK = "********"

private sealed interface TestResult {
    data class Ok(val info: dev.nguekwang.vnitas.data.api.InfoDto) : TestResult
    data class Failed(val reason: String) : TestResult
}


private tailrec fun android.content.Context.activity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.activity()
    else -> null
}
