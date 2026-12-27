package dev.nguekwang.media.ui.settings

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
import dev.nguekwang.media.BuildConfig
import dev.nguekwang.media.core.ErrorText
import dev.nguekwang.media.core.Format
import dev.nguekwang.media.data.settings.AppSettings
import dev.nguekwang.media.data.settings.ThemeMode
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
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var confirmBtOff by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var cacheInfo by remember { mutableStateOf("") }
    LaunchedEffect(s.apiBaseUrl) { if (url.isEmpty()) url = s.apiBaseUrl }
    LaunchedEffect(Unit) { token = if (a.c.secrets.getToken() != null) TOKEN_MASK else "" }
    val monitor = remember { AudioOutputMonitor(context.applicationContext) }
    DisposableEffect(Unit) {
        monitor.start()
        onDispose { monitor.stop() }
    }
    val output by monitor.state.collectAsState()

    suspend fun refreshCacheInfo() {
        val img = withContext(Dispatchers.IO) { File(context.cacheDir, "image_cache").walkTopDown().filter { it.isFile }.sumOf { it.length() } }
        val vth = withContext(Dispatchers.IO) { a.c.videoThumbDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
        cacheInfo = "再生 ${Format.size(a.c.mediaCacheEvictor.sizeBytes)}  画像 ${Format.size(img + vth)}"
    }
    LaunchedEffect(Unit) { refreshCacheInfo() }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("設定") },
            navigationIcon = { IconButton(onClick = { a.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") } },
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            SectionHeader("APIサーバーとB2の接続")
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(
                    "B2の鍵はアプリに入れず、APIサーバーに置きます。アプリはサーバーから期限付きのダウンロード用トークンを受け取ってB2から直接読み込みます。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = url, onValueChange = { url = it }, singleLine = true, label = { Text("APIサーバーのURL (https://...)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                OutlinedTextField(
                    value = token, onValueChange = { token = it }, singleLine = true, label = { Text("アプリのトークン") },
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Row(Modifier.padding(top = 8.dp)) {
                    Button(enabled = !testing, onClick = {
                        val u = url.trim().trimEnd('/')
                        if (!u.startsWith("https://")) {
                            testResult = "URLは https:// で始めてください(トークンを暗号化せずに送らないため)"
                            return@Button
                        }
                        testing = true
                        scope.launch {
                            a.c.settings.setApiBaseUrl(u)
                            if (token != TOKEN_MASK) a.c.secrets.setToken(token)
                            a.c.resetConnection()
                            testResult = try {
                                val info = a.c.api().info()
                                a.c.downloadAuth.current(forceRefresh = true)
                                "接続できました\nバケット: ${info.bucket}${if (info.prefix.isNotEmpty()) "  フォルダ: ${info.prefix}" else ""}\n" +
                                    "権限: ${if (info.role == "write") "読み書き" else "読み取りのみ"}\nダウンロード先: ${info.downloadHost}"
                            } catch (e: Exception) {
                                "接続できませんでした: ${ErrorText.of(e)}"
                            }
                            testing = false
                        }
                    }) { Text(if (testing) "確認中" else "保存して接続テスト") }
                    OutlinedButton(onClick = { a.syncNow() }, modifier = Modifier.padding(start = 8.dp)) { Text("今すぐ同期") }
                }
                testResult?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
                Text(
                    "最終同期: " + (if (s.lastSyncAt > 0) Format.date(s.lastSyncAt) else "まだ") + (if (s.lastSyncError.isNotEmpty()) "  (前回の失敗: ${s.lastSyncError})" else ""),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
                )
            }

            SectionHeader("同期")
            SwitchRow("自動同期", "B2の変更を定期的に取り込みます", s.autoSync) { v -> scope.launch { a.c.settings.setAutoSync(v) } }
            ChoiceRow("同期の間隔", "${s.syncIntervalHours} 時間ごと", listOf(1, 3, 6, 12, 24).map { "$it 時間ごと" to it }, enabled = s.autoSync) { v ->
                scope.launch { a.c.settings.setSyncIntervalHours(v) }
            }
            ListItem(
                modifier = Modifier.clickable {
                    scope.launch { a.c.db.files().resetFailedMetadata(); WorkScheduler.readMetadata(context); a.message("曲の情報を読み直しています") }
                },
                headlineContent = { Text("曲の情報を読み直す") },
                supportingContent = { Text("読めなかった曲名・アルバム・アートをもう一度読みます") },
            )

            SectionHeader("キャッシュ")
            ChoiceRow("再生キャッシュの上限", Format.size(s.mediaCacheMb.toLong() shl 20), listOf(256, 512, 1024, 2048, 4096, 8192).map { Format.size(it.toLong() shl 20) to it }) { v ->
                scope.launch { a.c.settings.setMediaCacheMb(v) }
            }
            ChoiceRow("画像キャッシュの上限", Format.size(s.imageCacheMb.toLong() shl 20) + "(次回起動から)", listOf(128, 256, 512, 1024, 2048).map { Format.size(it.toLong() shl 20) to it }) { v ->
                scope.launch { a.c.settings.setImageCacheMb(v) }
            }
            ListItem(
                modifier = Modifier.clickable { confirmClear = true },
                headlineContent = { Text("キャッシュを削除") },
                supportingContent = { Text("使用中: $cacheInfo  (ダウンロードしたファイルは消えません)") },
            )

            SectionHeader("再生")
            SwitchRow(
                "Bluetooth接続必須モード",
                "音楽はBluetoothイヤホンに出力しているときだけ再生します。外れたら即一時停止し、再接続しても自動では再生しません。今の出力: ${output.route.label}${output.deviceName?.let { " ($it)" } ?: ""}",
                s.bluetoothRequired,
            ) { v -> if (v) scope.launch { a.c.settings.setBluetoothRequired(true) } else confirmBtOff = true }
            SwitchRow("再生位置を保存", "動画・音楽を前回の続きから再生します", s.savePosition) { v -> scope.launch { a.c.settings.setSavePosition(v) } }
            ChoiceRow("動画の再生速度(初期値)", "${s.videoSpeed}x", listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).map { "${it}x" to it }) { v ->
                scope.launch { a.c.settings.setVideoSpeed(v) }
            }
            SwitchRow("音楽をシャッフル再生", "新しく再生するときの初期値", s.shuffle) { v ->
                scope.launch { a.c.settings.setShuffle(v) }
                a.player.controller.value?.shuffleModeEnabled = v
            }
            ChoiceRow(
                "リピート", repeatLabel(s.repeatMode),
                listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL, Player.REPEAT_MODE_ONE).map { repeatLabel(it) to it },
            ) { v ->
                scope.launch { a.c.settings.setRepeatMode(v) }
                a.player.controller.value?.repeatMode = v
            }

            SectionHeader("表示")
            ChoiceRow("テーマ", themeLabel(s.theme), ThemeMode.entries.map { themeLabel(it) to it }) { v -> scope.launch { a.c.settings.setTheme(v) } }

            SectionHeader("アプリ情報")
            ListItem(headlineContent = { Text("B2メディア") }, supportingContent = { Text("バージョン ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})  ${if (BuildConfig.DEBUG) "Debug" else "Release"}") })
            HorizontalDivider()
        }
    }

    if (confirmBtOff) AlertDialog(
        onDismissRequest = { confirmBtOff = false },
        title = { Text("Bluetooth接続必須モードをオフにしますか") },
        text = { Text("オフにすると、本体スピーカーや有線イヤホンからも音楽が流れるようになります。") },
        confirmButton = { TextButton(onClick = { confirmBtOff = false; scope.launch { a.c.settings.setBluetoothRequired(false) } }) { Text("オフにする") } },
        dismissButton = { TextButton(onClick = { confirmBtOff = false }) { Text("キャンセル") } },
    )
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("キャッシュを削除しますか") },
        text = { Text("再生キャッシュ・画像キャッシュ・動画のサムネイルを消します。次に開くときはB2から読み直します。") },
        confirmButton = {
            TextButton(onClick = {
                confirmClear = false
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val cache = a.c.mediaCache
                        cache.keys.toList().forEach { k -> runCatching { cache.removeResource(k) } }
                        SingletonImageLoader.get(context).let { it.diskCache?.clear(); it.memoryCache?.clear() }
                        a.c.videoThumbDir.listFiles()?.forEach { it.delete() }
                    }
                    refreshCacheInfo()
                    a.message("キャッシュを削除しました")
                }
            }) { Text("削除") }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("キャンセル") } },
    )
}

private const val TOKEN_MASK = "********"

private fun repeatLabel(m: Int) = when (m) {
    Player.REPEAT_MODE_ALL -> "全曲リピート"
    Player.REPEAT_MODE_ONE -> "1曲リピート"
    else -> "リピートしない"
}

private fun themeLabel(t: ThemeMode) = when (t) {
    ThemeMode.DARK -> "ダーク"
    ThemeMode.LIGHT -> "ライト"
    ThemeMode.SYSTEM -> "端末の設定に合わせる"
}

@Composable
private fun SwitchRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.clickable { onChange(!checked) },
        headlineContent = { Text(title) },
        supportingContent = { Text(body) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
    )
}

@Composable
private fun <T> ChoiceRow(title: String, value: String, options: List<Pair<String, T>>, enabled: Boolean = true, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.clickable(enabled = enabled) { open = true },
        headlineContent = { Text(title) },
        supportingContent = { Text(value) },
        trailingContent = {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (label, v) -> DropdownMenuItem(text = { Text(label) }, onClick = { onPick(v); open = false }) }
            }
        },
    )
}
