package dev.nguekwang.camera

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import dev.nguekwang.camera.ui.photo.ZoomableImage
import dev.nguekwang.camera.ui.theme.UnitasTheme
import dev.nguekwang.camera.ui.theme.Ground
import dev.nguekwang.camera.ui.theme.LightGray
import dev.nguekwang.camera.ui.video.FonsPlayer
import dev.nguekwang.camera.ui.video.SpeedButton
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Shows the snaps one by one, the same way horrea shows its photos and videos (owner,
 * 2026-12-31: the same UI and UX across the app): the bar on top with back, the place in the
 * list, the speed and delete; photos zoom like horrea's photos; videos and audio play in the
 * same player as horrea's videos (shuffle, repeat, 10 s skips). Swipe left or right for the
 * next or previous snap; the player's previous and next buttons move between the videos and
 * audio and the screen follows them.
 */
@UnstableApi
class SnapViewerActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    private val c get() = (application as App).container
    private lateinit var player: ExoPlayer
    private var snaps by mutableStateOf<List<File>>(emptyList())
    private var index by mutableIntStateOf(0)
    private var chrome by mutableStateOf(true)
    private var zoomed by mutableStateOf(false)
    private var speed by mutableStateOf(1.0f)

    /** The videos and audio, in the order the player has them. */
    private var playable: List<File> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.decorView.quiet()
        player = FonsPlayer.build(this)
        player.addListener(object : Player.Listener {
            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                speed = playbackParameters.speed
                lifecycleScope.launch { c.settings.setVideoSpeed(playbackParameters.speed) }
            }

            // Previous, next, shuffle and the end of a video move the player: the screen follows.
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val path = mediaItem?.mediaId ?: return
                val at = snaps.indexOfFirst { it.path == path }
                if (at >= 0 && at != index) show(at)
            }
        })
        lifecycleScope.launch {
            speed = c.settings.current().videoSpeed
            player.setPlaybackSpeed(speed)
        }
        reload(Int.MAX_VALUE)

        setContent {
            UnitasTheme {
                Box(Modifier.fillMaxSize().background(Ground).swipe(enabled = !zoomed) { show(index + it) }) {
                    val file = snaps.getOrNull(index)
                    if (file == null) {
                        Text(getString(R.string.no_snaps), color = LightGray, modifier = Modifier.align(Alignment.Center))
                    } else if (Snaps.isPhoto(file)) {
                        key(file.path) {
                            ZoomableImage(Uri.fromFile(file), file.name, file.path, onTap = { chrome = !chrome }, onZoomChanged = { zoomed = it })
                        }
                    } else {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                FonsPlayer.view(ctx, player, onControls = { chrome = it }).apply {
                                    // An audio snap shows the microphone mark where the picture would be.
                                    artworkDisplayMode = PlayerView.ARTWORK_DISPLAY_MODE_FIT
                                    defaultArtwork = ContextCompat.getDrawable(ctx, R.drawable.ic_snap_audio)
                                }
                            },
                        )
                    }
                    if (chrome || file == null) {
                        Row(
                            Modifier.fillMaxWidth().background(Color(0x88000000)).statusBarsPadding().padding(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { finish() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = LightGray) }
                            Text(
                                if (snaps.isEmpty()) "" else getString(R.string.snap_counter, index + 1, snaps.size),
                                color = LightGray,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (file != null && !Snaps.isPhoto(file)) SpeedButton(speed) { player.setPlaybackSpeed(it) }
                            if (file != null) {
                                IconButton(onClick = { deleteCurrent() }) { Icon(Icons.Filled.Delete, "Delete", tint = LightGray) }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Reads the snaps again and shows the one at [at] (the newest when past the end). */
    private fun reload(at: Int) {
        snaps = Snaps.list(this)
        playable = snaps.filterNot { Snaps.isPhoto(it) }
        player.setMediaItems(playable.map { MediaItem.Builder().setUri(Uri.fromFile(it)).setMediaId(it.path).build() })
        player.prepare()
        index = -1
        show(at.coerceIn(0, (snaps.size - 1).coerceAtLeast(0)))
    }

    private fun show(next: Int) {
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

    private fun deleteCurrent() {
        val file = snaps.getOrNull(index) ?: return
        player.stop()
        file.delete()
        reload(index)
    }

    override fun onStop() {
        player.pause()
        super.onStop()
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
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
