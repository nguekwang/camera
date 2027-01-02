package dev.nguekwang.vnitas.ui.temperatio

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.asFlow
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.util.UnstableApi
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.nguekwang.vnitas.BuildConfig
import dev.nguekwang.vnitas.FolderPickActivity
import dev.nguekwang.vnitas.R
import dev.nguekwang.vnitas.SaveFolder
import dev.nguekwang.vnitas.SelfUpdate
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.data.local.AppHistory
import dev.nguekwang.vnitas.data.local.HistoryEntry
import dev.nguekwang.vnitas.data.settings.AppSettings
import dev.nguekwang.vnitas.data.settings.B2Secret
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.ErrorBanner
import dev.nguekwang.vnitas.ui.common.FillButton
import dev.nguekwang.vnitas.ui.common.GroupFrame
import dev.nguekwang.vnitas.ui.common.GroupLine
import dev.nguekwang.vnitas.ui.common.InfoLine
import dev.nguekwang.vnitas.ui.common.KeyField
import dev.nguekwang.vnitas.ui.common.SubTabs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SUB_TABS = listOf(
    Icons.Filled.CloudSync to "Connections",
    Icons.Filled.PieChart to "Space",
    Icons.Filled.Update to "History",
    Icons.Filled.SystemUpdate to "Version",
)

/**
 * The settings, in four sub tabs (owner, 2027-01-02). The first three show B2, GitHub and this
 * phone in the same order and the same frame; frames split the groups, so there is no divider.
 */
@UnstableApi
@Composable
fun TemperatioScreen(a: Actions) {
    val sub by a.temperatioSub
    // Here, not in the sub tab: what is typed, and a test that is running, outlive a look at another sub tab.
    val scope = rememberCoroutineScope()
    val b2 = remember { KeyForm() }
    val github = remember { GitHubForm() }
    Column(Modifier.fillMaxSize()) {
        SubTabs(sub, SUB_TABS, { a.temperatioSub.intValue = it })
        // Each sub tab starts at its own top.
        key(sub) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 32.dp)) {
                when (sub) {
                    0 -> {
                        B2Connection(a, b2, scope)
                        GitHubSettings(a, github, scope)
                        LocalRoot()
                    }
                    1 -> SpaceTab(a)
                    2 -> {
                        HistoryGroup(a.c.history, AppHistory.B2, Icons.Filled.Cloud)
                        HistoryGroup(a.c.history, AppHistory.GITHUB, Icons.Filled.Code)
                    }
                    else -> {
                        val update by SelfUpdate.step.collectAsState()
                        UpdateArea(update, SelfUpdate::updateNow)
                        HistoryGroup(a.c.history, AppHistory.APP, Icons.Filled.SystemUpdate)
                    }
                }
            }
        }
    }
}

/** What the B2 fields hold, and how the last connection test ended. */
private class KeyForm {
    var loaded = false
    var keyId by mutableStateOf("")
    var appKey by mutableStateOf("")
    var bucket by mutableStateOf("")
    var result by mutableStateOf<TestResult?>(null)
    var testing by mutableStateOf(false)
}

@UnstableApi
@Composable
private fun B2Connection(a: Actions, f: KeyForm, scope: CoroutineScope) {
    val s by a.c.settings.flow.collectAsState(initial = AppSettings())
    val context = LocalContext.current
    val syncing by produceState(false) {
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkLiveData("sync-now").asFlow().collect { list ->
            value = list.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
        }
    }
    LaunchedEffect(s.bucket) {
        if (f.bucket.isEmpty()) f.bucket = s.bucket
    }
    LaunchedEffect(Unit) {
        if (f.loaded) return@LaunchedEffect
        val stored = withContext(Dispatchers.IO) { a.c.secrets.get() }
        // The keyID is not secret (it is like a user name); the applicationKey is never shown again.
        f.keyId = stored?.keyId.orEmpty()
        f.appKey = if (stored != null) TOKEN_MASK else ""
        f.loaded = true
    }

    /** Saves the key and bucket, then connects with them. */
    suspend fun connect(): TestResult = try {
        val changed = s.bucket != f.bucket
        a.c.settings.setBucket(f.bucket)
        withContext(Dispatchers.IO) {
            val key = if (f.appKey == TOKEN_MASK) a.c.secrets.get()?.appKey.orEmpty() else f.appKey
            a.c.secrets.set(B2Secret(f.keyId, key))
            if (changed) a.c.mediaCache.keys.toList().forEach { k -> runCatching { a.c.mediaCache.removeResource(k) } }
        }
        f.appKey = TOKEN_MASK
        a.c.resetConnection()
        val info = a.c.api().info()
        a.c.downloadAuth.current(forceRefresh = true)
        TestResult.Ok(info)
    } catch (e: Exception) {
        TestResult.Failed(ErrorText.of(e))
    }

    GroupFrame {
        GroupLine(Icons.Filled.Cloud, "B2", s.bucket.ifEmpty { "\u2014" })
        KeyField(f.keyId, { f.keyId = it }, Icons.Filled.Badge, "B2 keyID", "keyID")
        KeyField(f.appKey, { f.appKey = it }, Icons.Filled.Key, "B2 applicationKey", "applicationKey", secret = true)
        KeyField(f.bucket, { f.bucket = it }, Icons.Filled.Inventory2, "Bucket", "bucket")
        KeyButtons(Guides.B2, f.testing, "Save and test connection", onConnect = {
            if (f.keyId.isBlank() || f.appKey.isBlank() || f.bucket.isBlank()) {
                f.result = TestResult.Failed("Enter the keyID, applicationKey and bucket")
                return@KeyButtons
            }
            f.testing = true
            scope.launch {
                val bucket = f.bucket
                val result = connect()
                f.result = result
                a.c.history.add(HistoryEntry(AppHistory.B2, "connect", result is TestResult.Ok, bucket, error = (result as? TestResult.Failed)?.reason))
                f.testing = false
            }
        }, middle = {
            FillButton(onClick = { if (!syncing) a.syncNow() }, modifier = Modifier.weight(1f)) {
                if (syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Filled.Refresh, "Sync the B2 list", Modifier.size(18.dp))
            }
        })
        when (val r = f.result) {
            is TestResult.Ok -> Column(Modifier.padding(top = 8.dp)) {
                InfoLine(Icons.Filled.CheckCircle, r.info.bucket, "Connected. Bucket")
                if (r.info.downloadHost.isNotEmpty()) InfoLine(Icons.Filled.Dns, r.info.downloadHost, "Download host")
            }
            // The reason stays as text: the warning sign alone would not say how to fix it.
            is TestResult.Failed -> InfoLine(Icons.Filled.Warning, r.reason, "Could not connect", MaterialTheme.colorScheme.error)
            null -> {}
        }
        if (s.lastSyncError.isNotEmpty()) {
            val (cause, next) = ErrorText.lines(s.lastSyncError)
            ErrorBanner(if (next == null) cause else "$cause\n$next")
        }
    }
}

/** The folder local:// starts at. */
@Composable
private fun LocalRoot() {
    val context = LocalContext.current
    var shown by remember { mutableIntStateOf(0) }
    // Read again when coming back from Android's folder picker.
    LifecycleResumeEffect(Unit) { shown++; onPauseOrDispose {} }
    val root = remember(shown) { SaveFolder(context).uri?.let(SaveFolder::label) }
    GroupFrame {
        // Nothing chosen yet: local:// is the whole storage.
        GroupLine(Icons.Filled.PhoneAndroid, "This device", root ?: "Internal storage")
        FillButton(onClick = { context.startActivity(Intent(context, FolderPickActivity::class.java)) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.FolderOpen, stringResource(R.string.local_root), Modifier.size(18.dp))
        }
    }
}

/**
 * The app's version in a frame, as wide as the other groups. A tap anywhere in it checks for an
 * update and installs it: a turning mark while that goes on, then "latest" or why it failed.
 */
@Composable
internal fun UpdateArea(update: SelfUpdate.Step?, onClick: () -> Unit) {
    GroupFrame(onClick) {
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
