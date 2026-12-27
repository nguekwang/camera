package dev.nguekwang.media.ui.music

import dev.nguekwang.media.ui.common.EmptyState
import dev.nguekwang.media.ui.common.icon
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import dev.nguekwang.media.core.Format
import dev.nguekwang.media.data.settings.AppSettings
import dev.nguekwang.media.playback.AudioOutputMonitor
import dev.nguekwang.media.playback.OutputRoute
import dev.nguekwang.media.ui.Actions
import dev.nguekwang.media.ui.NowPlaying
import dev.nguekwang.media.ui.PlayerConnection
import kotlinx.coroutines.delay

@UnstableApi
@Composable
fun MiniPlayer(now: NowPlaying, player: PlayerConnection, onOpen: () -> Unit) {
    val controller by player.controller.collectAsState()
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(now.mediaId, now.isPlaying, controller) {
        while (true) {
            val c = controller
            progress = if (c != null && now.durationMs > 0) (c.currentPosition.toFloat() / now.durationMs).coerceIn(0f, 1f) else 0f
            if (!now.isPlaying) break
            delay(1000)
        }
    }
    Surface(tonalElevation = 3.dp) {
        Column {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(2.dp))
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    if (now.artUri != null) AsyncImage(now.artUri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Icon(Icons.Filled.Album, null)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(now.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text(now.error ?: now.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                        color = if (now.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { controller?.seekToPreviousMediaItem() }, enabled = now.hasPrevious) { Icon(Icons.Filled.SkipPrevious, "Previous") }
                IconButton(onClick = { player.togglePlay() }) {
                    Icon(if (now.playWhenReady) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (now.playWhenReady) "Pause" else "Play")
                }
                IconButton(onClick = { controller?.seekToNextMediaItem() }, enabled = now.hasNext) { Icon(Icons.Filled.SkipNext, "Next") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun NowPlayingScreen(a: Actions) {
    val now by a.player.state.collectAsState()
    val controller by a.player.controller.collectAsState()
    val settings by a.c.settings.flow.collectAsState(initial = AppSettings())
    val context = LocalContext.current
    val monitor = remember { AudioOutputMonitor(context.applicationContext) }
    DisposableEffect(Unit) {
        monitor.start()
        onDispose { monitor.stop() }
    }
    val output by monitor.state.collectAsState()
    val fav by (now.mediaId?.let { a.c.repository.isFavorite(it) } ?: kotlinx.coroutines.flow.flowOf(false)).collectAsState(initial = false)

    var position by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(controller, now.mediaId, now.isPlaying) {
        while (true) {
            controller?.let { position = it.currentPosition }
            delay(500)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Icon(Icons.Filled.GraphicEq, null) },
            navigationIcon = { IconButton(onClick = { a.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        )
        if (now.mediaId == null) {
            EmptyState(Icons.Filled.MusicOff)
            return@Column
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.fillMaxWidth(0.85f).aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (now.artUri != null) AsyncImage(now.artUri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Filled.Album, null, modifier = Modifier.size(96.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(now.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOf(now.artist, now.album).filter { it.isNotBlank() }.joinToString("  "), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { now.mediaId?.let { id -> a.run { a.c.repository.setFavorite(id, !fav) } } }) {
                    Icon(if (fav) Icons.Filled.Star else Icons.Filled.StarBorder, "Favorites")
                }
            }
            Spacer(Modifier.height(8.dp))
            val dur = now.durationMs.coerceAtLeast(1)
            Slider(
                value = dragging ?: (position.toFloat() / dur).coerceIn(0f, 1f),
                onValueChange = { dragging = it },
                onValueChangeFinished = {
                    dragging?.let { controller?.seekTo((it * dur).toLong()) }
                    dragging = null
                },
                enabled = now.durationMs > 0,
            )
            Row(Modifier.fillMaxWidth()) {
                Text(Format.duration(dragging?.let { (it * dur).toLong() } ?: position), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                Text(Format.duration(now.durationMs), style = MaterialTheme.typography.labelSmall)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { controller?.shuffleModeEnabled = !now.shuffle }) {
                    Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (now.shuffle) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { controller?.seekToPrevious() }) { Icon(Icons.Filled.SkipPrevious, "Previous", modifier = Modifier.size(36.dp)) }
                FilledIconButton(onClick = { a.player.togglePlay() }, modifier = Modifier.size(68.dp), colors = IconButtonDefaults.filledIconButtonColors()) {
                    Icon(if (now.playWhenReady) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (now.playWhenReady) "Pause" else "Play", modifier = Modifier.size(40.dp))
                }
                IconButton(onClick = { controller?.seekToNext() }, enabled = now.hasNext) { Icon(Icons.Filled.SkipNext, "Next", modifier = Modifier.size(36.dp)) }
                IconButton(onClick = {
                    controller?.repeatMode = when (now.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                }) {
                    Icon(
                        if (now.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repeat",
                        tint = if (now.repeatMode != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            now.error?.let { err ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text(err, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                }
                OutlinedButton(onClick = { a.player.retry() }) { Icon(Icons.Filled.Refresh, "Retry") }
            }
            Spacer(Modifier.height(8.dp))
            val bt = output.route == OutputRoute.BLUETOOTH
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(output.route.icon, output.route.label,
                    tint = if (bt) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                output.deviceName?.let {
                    Spacer(Modifier.width(6.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (settings.bluetoothRequired && !bt) {
                    Spacer(Modifier.width(10.dp))
                    Icon(Icons.Filled.BluetoothDisabled, "Connect Bluetooth earphones to play", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
