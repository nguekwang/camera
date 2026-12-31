package dev.nguekwang.media.ui.settings

import dev.nguekwang.media.ui.common.icon
import dev.nguekwang.media.ui.common.CancelButton
import dev.nguekwang.media.ui.common.OkButton
import dev.nguekwang.media.ui.common.DialogTitle
import dev.nguekwang.media.ui.common.InfoLine
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import dev.nguekwang.media.Host
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.nguekwang.media.core.ErrorText
import dev.nguekwang.media.core.Format
import dev.nguekwang.media.data.settings.AppSettings
import dev.nguekwang.media.data.settings.B2Secret
import dev.nguekwang.media.data.api.B2Direct
import dev.nguekwang.media.data.work.WorkScheduler
import dev.nguekwang.media.playback.AudioOutputMonitor
import dev.nguekwang.media.ui.Actions
import dev.nguekwang.media.ui.common.SectionHeader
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
    var prefix by remember { mutableStateOf("") }
    var confirmForget by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<TestResult?>(null) }
    var testing by remember { mutableStateOf(false) }
    var confirmBtOff by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var cacheInfo by remember { mutableStateOf("") }
    LaunchedEffect(s.bucket) {
        if (bucket.isEmpty()) bucket = s.bucket
        if (prefix.isEmpty()) prefix = s.prefix
    }
    LaunchedEffect(Unit) {
        val stored = withContext(Dispatchers.IO) { a.c.secrets.get() }
        // The keyID is not secret (it is like a user name); the applicationKey is never shown again.
        keyId = stored?.keyId.orEmpty()
        appKey = if (stored != null) TOKEN_MASK else ""
    }
    val monitor = remember { AudioOutputMonitor(context.applicationContext) }
    DisposableEffect(Unit) {
        monitor.start()
        onDispose { monitor.stop() }
    }
    val output by monitor.state.collectAsState()

    suspend fun refreshCacheInfo() {
        val img = withContext(Dispatchers.IO) { File(context.cacheDir, "image_cache").walkTopDown().filter { it.isFile }.sumOf { it.length() } }
        val vth = withContext(Dispatchers.IO) { a.c.videoThumbDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
        cacheInfo = Format.size(a.c.mediaCacheEvictor.sizeBytes + img + vth)
    }
    LaunchedEffect(Unit) { refreshCacheInfo() }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Icon(Icons.Filled.Settings, null) },
            navigationIcon = { IconButton(onClick = { a.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            SectionHeader(Icons.Filled.Cloud)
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
                OutlinedTextField(
                    value = prefix, onValueChange = { prefix = it }, singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Folder, "Folder (optional)") }, placeholder = { Text("/") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(enabled = !testing, onClick = {
                        val p = B2Direct.normalizePrefix(prefix)
                        if (keyId.isBlank() || appKey.isBlank() || bucket.isBlank() || p == null) {
                            testResult = TestResult.Failed(if (p == null) "Invalid folder" else "Enter the keyID, applicationKey and bucket")
                            return@Button
                        }
                        testing = true
                        scope.launch {
                            val changed = s.bucket != bucket || s.prefix != p
                            a.c.settings.setBucket(bucket, p)
                            withContext(Dispatchers.IO) {
                                val key = if (appKey == TOKEN_MASK) a.c.secrets.get()?.appKey.orEmpty() else appKey
                                a.c.secrets.set(B2Secret(keyId, key))
                                if (changed) a.c.mediaCache.keys.toList().forEach { k -> runCatching { a.c.mediaCache.removeResource(k) } }
                            }
                            appKey = TOKEN_MASK
                            prefix = p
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
                    OutlinedButton(onClick = { a.syncNow() }, modifier = Modifier.padding(start = 8.dp)) { Icon(Icons.Filled.Refresh, "Sync now") }
                    OutlinedButton(onClick = { confirmForget = true }, modifier = Modifier.padding(start = 8.dp)) { Icon(Icons.Filled.KeyOff, "Delete the key from this phone") }
                }
                when (val r = testResult) {
                    is TestResult.Ok -> Column(Modifier.padding(top = 8.dp)) {
                        InfoLine(Icons.Filled.CheckCircle, r.info.bucket, "Connected. Bucket")
                        if (r.info.prefix.isNotEmpty()) InfoLine(Icons.Filled.Folder, r.info.prefix, "Folder")
                        InfoLine(if (r.info.role == "write") Icons.Filled.Edit else Icons.Filled.Visibility, "", if (r.info.role == "write") "Read and write" else "Read only")
                        if (r.info.downloadHost.isNotEmpty()) InfoLine(Icons.Filled.Dns, r.info.downloadHost, "Download host")
                    }
                    // The reason stays as text: the warning sign alone would not say how to fix it.
                    is TestResult.Failed -> InfoLine(Icons.Filled.Warning, r.reason, "Could not connect", MaterialTheme.colorScheme.error)
                    null -> {}
                }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Sync, "Last sync", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("  " + (if (s.lastSyncAt > 0) Format.date(s.lastSyncAt) else "\u2014"), style = MaterialTheme.typography.bodySmall)
                }
                if (s.lastSyncError.isNotEmpty()) InfoLine(Icons.Filled.Warning, s.lastSyncError, "Last failure", MaterialTheme.colorScheme.error)
            }

            SectionHeader(Icons.Filled.Sync)
            SwitchRow(Icons.Filled.Autorenew, "Auto sync", s.autoSync) { v -> scope.launch { a.c.settings.setAutoSync(v) } }
            ChoiceRow(Icons.Filled.Schedule, "Sync interval", Opt("${s.syncIntervalHours}h"), listOf(1, 3, 6, 12, 24).map { Opt("${it}h") to it }, enabled = s.autoSync) { v ->
                scope.launch { a.c.settings.setSyncIntervalHours(v) }
            }
            ListItem(
                modifier = Modifier.clickable {
                    scope.launch { a.c.db.files().resetFailedMetadata(); WorkScheduler.readMetadata(context) }
                },
                leadingContent = { Icon(Icons.Filled.LibraryMusic, "Reread track info") },
                headlineContent = { Icon(Icons.Filled.Refresh, null) },
            )

            SectionHeader(Icons.Filled.Cached)
            ChoiceRow(Icons.Filled.MusicVideo, "Playback cache limit", Opt(Format.size(s.mediaCacheMb.toLong() shl 20)), listOf(256, 512, 1024, 2048, 4096, 8192).map { Opt(Format.size(it.toLong() shl 20)) to it }) { v ->
                scope.launch { a.c.settings.setMediaCacheMb(v) }
            }
            // The new image cache size takes effect at the next start.
            ChoiceRow(Icons.Filled.Image, "Image cache limit", Opt(Format.size(s.imageCacheMb.toLong() shl 20)), listOf(128, 256, 512, 1024, 2048).map { Opt(Format.size(it.toLong() shl 20)) to it }) { v ->
                scope.launch { a.c.settings.setImageCacheMb(v) }
            }
            ListItem(
                modifier = Modifier.clickable { confirmClear = true },
                leadingContent = { Icon(Icons.Filled.DeleteSweep, "Clear cache") },
                headlineContent = { Text(cacheInfo) },
            )

            SectionHeader(Icons.Filled.PlayCircle)
            SwitchRow(
                Icons.Filled.BluetoothAudio, "Bluetooth-only mode", s.bluetoothRequired,
                extra = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(output.route.icon, output.route.label, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        output.deviceName?.let { Text("  $it", style = MaterialTheme.typography.bodySmall) }
                    }
                },
            ) { v -> if (v) scope.launch { a.c.settings.setBluetoothRequired(true) } else confirmBtOff = true }
            SwitchRow(Icons.Filled.Bookmark, "Save playback position", s.savePosition) { v -> scope.launch { a.c.settings.setSavePosition(v) } }
            ChoiceRow(Icons.Filled.Speed, "Default video speed", Opt("${s.videoSpeed}x"), listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).map { Opt("${it}x") to it }) { v ->
                scope.launch { a.c.settings.setVideoSpeed(v) }
            }
            SwitchRow(Icons.Filled.Shuffle, "Shuffle music", s.shuffle) { v ->
                scope.launch { a.c.settings.setShuffle(v) }
                a.player.controller.value?.shuffleModeEnabled = v
            }
            ChoiceRow(
                Icons.Filled.Repeat, "Repeat", Opt(icon = repeatIcon(s.repeatMode)),
                listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL, Player.REPEAT_MODE_ONE).map { Opt(icon = repeatIcon(it)) to it },
            ) { v ->
                scope.launch { a.c.settings.setRepeatMode(v) }
                a.player.controller.value?.repeatMode = v
            }

            if (Host.folders.isNotEmpty()) {
                // The camera's folders: the save folder for events and the screenshot folder.
                SectionHeader(Icons.Filled.PhotoCamera)
                var shown by remember { mutableStateOf(0) }
                // Read again when coming back from Android's folder picker.
                LifecycleResumeEffect(Unit) { shown++; onPauseOrDispose {} }
                Host.folders.forEach { f ->
                    val label = remember(shown) { f.label(context) }
                    ListItem(
                        modifier = Modifier.clickable { context.activity()?.let(f.pick) },
                        leadingContent = { Icon(f.icon, f.description) },
                        headlineContent = { Text(label ?: "\u2014") },
                    )
                }
            }

            SectionHeader(Icons.Filled.Info)
            ListItem(headlineContent = { Text("v${Host.versionName} (${Host.versionCode})") })
            HorizontalDivider()
        }
    }

    if (confirmForget) AlertDialog(
        onDismissRequest = { confirmForget = false },
        title = { DialogTitle(Icons.Filled.KeyOff) },
        confirmButton = {
            OkButton({
                confirmForget = false
                scope.launch {
                    withContext(Dispatchers.IO) { a.c.secrets.forget() }
                    a.c.resetConnection()
                    keyId = ""
                    appKey = ""
                    testResult = null
                }
            })
        },
        dismissButton = { CancelButton { confirmForget = false } },
    )
    if (confirmBtOff) AlertDialog(
        onDismissRequest = { confirmBtOff = false },
        title = { DialogTitle(Icons.Filled.BluetoothDisabled) },
        confirmButton = { OkButton({ confirmBtOff = false; scope.launch { a.c.settings.setBluetoothRequired(false) } }) },
        dismissButton = { CancelButton { confirmBtOff = false } },
    )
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

private const val TOKEN_MASK = "********"

private sealed interface TestResult {
    data class Ok(val info: dev.nguekwang.media.data.api.InfoDto) : TestResult
    data class Failed(val reason: String) : TestResult
}

/** A choice value: a short value (a size, "3h", "1.5x") or an icon. */
private data class Opt(val text: String? = null, val icon: ImageVector? = null)

@Composable
private fun OptView(o: Opt) {
    if (o.icon != null) Icon(o.icon, null) else Text(o.text ?: "")
}

private fun repeatIcon(m: Int) = when (m) {
    Player.REPEAT_MODE_ALL -> Icons.Filled.Repeat
    Player.REPEAT_MODE_ONE -> Icons.Filled.RepeatOne
    else -> Icons.AutoMirrored.Filled.ArrowRightAlt
}

/** A switch row: the icon says what it turns on ([label] is for TalkBack only). */
@Composable
private fun SwitchRow(icon: ImageVector, label: String, checked: Boolean, extra: (@Composable () -> Unit)? = null, onChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.clickable { onChange(!checked) },
        leadingContent = { Icon(icon, label) },
        headlineContent = { extra?.invoke() },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
    )
}

@Composable
private fun <T> ChoiceRow(icon: ImageVector, label: String, value: Opt, options: List<Pair<Opt, T>>, enabled: Boolean = true, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.clickable(enabled = enabled) { open = true },
        leadingContent = { Icon(icon, label) },
        headlineContent = { OptView(value) },
        trailingContent = {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (o, v) -> DropdownMenuItem(text = { OptView(o) }, onClick = { onPick(v); open = false }) }
            }
        },
    )
}

private tailrec fun android.content.Context.activity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.activity()
    else -> null
}
