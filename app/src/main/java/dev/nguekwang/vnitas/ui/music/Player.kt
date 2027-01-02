package dev.nguekwang.vnitas.ui.music

import dev.nguekwang.vnitas.ui.common.PlayIcon
import dev.nguekwang.vnitas.ui.common.ShownIconButton
import dev.nguekwang.vnitas.ui.theme.DarkGray
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.common.TimeText
import dev.nguekwang.vnitas.ui.common.icon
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
import dev.nguekwang.vnitas.ui.common.AppSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import dev.nguekwang.vnitas.playback.AudioOutputMonitor
import dev.nguekwang.vnitas.playback.OutputRoute
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.NowPlaying
import dev.nguekwang.vnitas.ui.common.seekTaps
import dev.nguekwang.vnitas.ui.togglePlay
import kotlinx.coroutines.delay

/**
 * The bar above the tabs for what plays while its player screen is away: the music, or a video
 * swiped down (then with its [picture] in place of the cover). A tap opens the player screen.
 */
@UnstableApi
@Composable
fun MiniPlayer(now: NowPlaying, controller: Player?, onOpen: () -> Unit, picture: (@Composable () -> Unit)? = null) {
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(now.mediaId, now.isPlaying, controller) {
        while (true) {
            val c = controller
            progress = if (c != null && now.durationMs > 0) (c.currentPosition.toFloat() / now.durationMs).coerceIn(0f, 1f) else 0f
            if (!now.isPlaying) break
            delay(1000)
        }
    }
    Surface {
        Column {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(2.dp))
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.height(44.dp).aspectRatio(if (picture != null) 16f / 9f else 1f).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    if (picture != null) picture()
                    else if (now.artUri != null) AsyncImage(now.artUri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Icon(Icons.Filled.Album, null)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(now.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text(now.error ?: now.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                        color = if (now.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ShownIconButton(onClick = { controller?.seekToPreviousMediaItem() }, enabled = now.hasPrevious) { Icon(Icons.Filled.SkipPrevious, "Previous") }
                IconButton(onClick = { controller?.togglePlay() }) {
                    PlayIcon(now.playWhenReady)
                }
                ShownIconButton(onClick = { controller?.seekToNextMediaItem() }, enabled = now.hasNext) { Icon(Icons.Filled.SkipNext, "Next") }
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
    val context = LocalContext.current
    val monitor = remember { AudioOutputMonitor(context.applicationContext) }
    DisposableEffect(Unit) {
        monitor.start()
        onDispose { monitor.stop() }
    }
    val output by monitor.state.collectAsState()

    var position by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(controller, now.mediaId, now.isPlaying) {
        while (true) {
            controller?.let { position = it.currentPosition }
            delay(500)
        }
    }

    // Centered across and down (AGENTS.md).
    Column(Modifier.fillMaxSize().seekTaps { controller }, verticalArrangement = Arrangement.Center) {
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
            Text(now.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(listOf(now.artist, now.album).filter { it.isNotBlank() }.joinToString("  "), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            val dur = now.durationMs.coerceAtLeast(1)
            AppSlider(
                value = dragging ?: (position.toFloat() / dur).coerceIn(0f, 1f),
                onValueChange = { dragging = it },
                // Not disabled while the length is unknown (Material would make it see-through): a seek then does nothing.
                onValueChangeFinished = {
                    dragging?.let { if (now.durationMs > 0) controller?.seekTo((it * dur).toLong()) }
                    dragging = null
                },
            )
            Row(Modifier.fillMaxWidth()) {
                TimeText(dragging?.let { (it * dur).toLong() } ?: position, Modifier.weight(1f), MaterialTheme.typography.labelSmall)
                TimeText(now.durationMs, style = MaterialTheme.typography.labelSmall)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { controller?.shuffleModeEnabled = !now.shuffle }) {
                    // On or off shows by the symbol's shape, not a dimmer color (owner, 2026-12-31).
                    Icon(if (now.shuffle) Icons.Filled.ShuffleOn else Icons.Filled.Shuffle, "Shuffle")
                }
                IconButton(onClick = { controller?.seekToPrevious() }) { Icon(Icons.Filled.SkipPrevious, "Previous", modifier = Modifier.size(36.dp)) }
                FilledIconButton(onClick = { a.player.togglePlay() }, modifier = Modifier.size(68.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = DarkGray, contentColor = MaterialTheme.colorScheme.onSurface)) {
                    PlayIcon(now.playWhenReady, Modifier.size(40.dp))
                }
                ShownIconButton(onClick = { controller?.seekToNext() }, enabled = now.hasNext) { Icon(Icons.Filled.SkipNext, "Next", modifier = Modifier.size(36.dp)) }
                IconButton(onClick = {
                    controller?.repeatMode = when (now.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                }) {
                    Icon(
                        when (now.repeatMode) {
                            Player.REPEAT_MODE_ONE -> Icons.Filled.RepeatOneOn
                            Player.REPEAT_MODE_ALL -> Icons.Filled.RepeatOn
                            else -> Icons.Filled.Repeat
                        },
                        "Repeat",
                    )
                }
            }
            now.error?.let { err ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text(err, color = MaterialTheme.colorScheme.error, textAlign = dev.nguekwang.vnitas.ui.common.alignFor(err))
                }
                OutlinedButton(onClick = { a.player.retry() }) { Icon(Icons.Filled.Refresh, "Retry") }
            }
            Spacer(Modifier.height(8.dp))
            val bt = output.route == OutputRoute.BLUETOOTH
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(output.route.icon, output.route.label,
                    modifier = Modifier.size(18.dp))
                output.deviceName?.let {
                    Spacer(Modifier.width(6.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
