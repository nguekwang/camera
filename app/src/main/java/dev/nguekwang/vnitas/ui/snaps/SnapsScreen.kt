package dev.nguekwang.vnitas.ui.snaps

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import dev.nguekwang.vnitas.MainActivity
import dev.nguekwang.vnitas.R
import dev.nguekwang.vnitas.Snaps
import dev.nguekwang.vnitas.AppContainer
import dev.nguekwang.vnitas.playback.ScreenPlayback
import dev.nguekwang.vnitas.ui.common.StepBar
import dev.nguekwang.vnitas.ui.common.ViewerBar
import dev.nguekwang.vnitas.ui.photo.ZoomableImage
import dev.nguekwang.vnitas.ui.theme.Ground
import dev.nguekwang.vnitas.ui.theme.LightGray
import dev.nguekwang.vnitas.ui.video.AppPlayer
import dev.nguekwang.vnitas.ui.video.SpeedButton
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * The snaps taken on the fons tab, shown inside the horrea tab with the same viewer as horrea's
 * photos and videos (owner, 2027-01-01: one viewer; opening content from fons switches the tab).
 * The newest snap first. Photos zoom like horrea's photos; videos and audio play in the same
 * player as horrea's videos. Swipe left or right for the next or previous snap; the player's
 * previous and next buttons move between the videos and audio and the screen follows them.
 * Back returns to the fons tab ([onBack]).
 */
@UnstableApi
@Composable
fun SnapsScreen(c: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember { SnapsState(context) }
    val player = state.player
    DisposableEffect(Unit) {
        // With another app in front or the screen off, the sound plays on.
        val playback = ScreenPlayback(context, player, MainActivity::class.java)
        val listener = object : Player.Listener {
            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                state.speed = playbackParameters.speed
                scope.launch { c.settings.setVideoSpeed(playbackParameters.speed) }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val path = mediaItem?.mediaId ?: return
                val at = state.snaps.indexOfFirst { it.path == path }
                if (at >= 0 && at != state.index) state.show(at)
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            playback.close()
            player.release()
        }
    }
    LaunchedEffect(Unit) {
        state.speed = c.settings.current().videoSpeed
        player.setPlaybackSpeed(state.speed)
    }
    BackHandler(onBack = onBack)

    Box(Modifier.fillMaxSize().background(Ground).swipe(enabled = !state.zoomed) { state.show(state.index + it) }) {
        val file = state.snaps.getOrNull(state.index)
        if (file == null) {
            Text(stringResource(R.string.no_snaps), color = LightGray, modifier = Modifier.align(Alignment.Center))
        } else if (Snaps.isPhoto(file)) {
            key(file.path) {
                ZoomableImage(Uri.fromFile(file), file.name, file.path, onTap = { state.chrome = !state.chrome }, onZoomChanged = { state.zoomed = it })
            }
        } else {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    AppPlayer.view(ctx, player, onControls = { state.chrome = it }).apply {
                        // An audio snap shows the microphone mark where the picture would be.
                        artworkDisplayMode = PlayerView.ARTWORK_DISPLAY_MODE_FIT
                        defaultArtwork = ContextCompat.getDrawable(ctx, R.drawable.ic_snap_audio)
                    }
                },
            )
        }
        if (state.chrome || file == null) {
            ViewerBar("") {
                if (file != null && !Snaps.isPhoto(file)) SpeedButton(state.speed) { player.setPlaybackSpeed(it) }
                if (file != null) {
                    IconButton(onClick = { state.deleteCurrent() }) { Icon(Icons.Filled.Delete, "Delete", tint = LightGray) }
                }
            }
        }
        // Where this snap is among all of them, in place of a "3 / 10" count.
        StepBar(state.snaps.size, state.index, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 2.dp))
    }
}

/** The snaps, the one shown, and the player for the videos and audio among them. */
@UnstableApi
private class SnapsState(private val context: android.content.Context) {
    val player: ExoPlayer = AppPlayer.build(context)
    var snaps by mutableStateOf<List<File>>(emptyList())
    var index by mutableIntStateOf(0)
    var chrome by mutableStateOf(true)
    var zoomed by mutableStateOf(false)
    var speed by mutableStateOf(1.0f)

    /** The videos and audio, in the order the player has them. */
    private var playable: List<File> = emptyList()

    init {
        reload(Int.MAX_VALUE)
    }

    /** Reads the snaps again and shows the one at [at] (the newest when past the end). */
    fun reload(at: Int) {
        snaps = Snaps.list(context)
        playable = snaps.filterNot { Snaps.isPhoto(it) }
        player.setMediaItems(
            playable.map {
                MediaItem.Builder().setUri(Uri.fromFile(it)).setMediaId(it.path)
                    // The name the playback notification shows.
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(it.name).build())
                    .build()
            }
        )
        player.prepare()
        index = -1
        show(at.coerceIn(0, (snaps.size - 1).coerceAtLeast(0)))
    }

    fun show(next: Int) {
        if (snaps.isEmpty()) {
            index = 0
            player.pause()
            return
        }
        val target = next.coerceIn(0, snaps.lastIndex)
        if (target == index) return
        index = target
        zoomed = false
        chrome = true
        val file = snaps[target]
        val at = playable.indexOfFirst { it.path == file.path }
        if (at < 0) {
            player.pause()
        } else {
            if (player.currentMediaItemIndex != at) player.seekTo(at, 0)
            player.play()
        }
    }

    fun deleteCurrent() {
        val file = snaps.getOrNull(index) ?: return
        player.stop()
        file.delete()
        reload(index)
    }
}

/**
 * A sideways swipe of 64 dp calls [onSwipe] with +1 (to the left: next) or -1 (to the right:
 * previous). It looks before the player and the photo do, so a swipe works over both; a pinch
 * or a mostly vertical drag is left to them.
 */
private fun Modifier.swipe(enabled: Boolean, onSwipe: (Int) -> Unit): Modifier = if (!enabled) this else pointerInput(Unit) {
    val limit = 64.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var total = Offset.Zero
        var done = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.size > 1 && !done) return@awaitEachGesture
            val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            if (done) {
                event.changes.forEach { it.consume() }
            } else {
                total += change.positionChange()
                if (abs(total.x) > limit && abs(total.x) > 2 * abs(total.y)) {
                    done = true
                    event.changes.forEach { it.consume() }
                    onSwipe(if (total.x < 0) 1 else -1)
                }
            }
            if (!change.pressed) return@awaitEachGesture
        }
    }
}
