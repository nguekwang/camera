package dev.nguekwang.vnitas.ui.video

import dev.nguekwang.vnitas.ui.common.ViewerBar
import dev.nguekwang.vnitas.ui.common.FillButton
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.*
import android.content.pm.ActivityInfo
import android.content.Context
import dev.nguekwang.vnitas.Fixed
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.playback.MediaItems
import dev.nguekwang.vnitas.playback.ScreenPlayback
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import dev.nguekwang.vnitas.ui.theme.Ground
import dev.nguekwang.vnitas.ui.theme.LightGray

/**
 * Full-screen video player. Streams from B2 with Range requests through the
 * shared media cache, so seeking fetches only the needed bytes. Survives
 * rotation (configChanges in the manifest) without rebuffering. The player and its controls
 * come from [AppPlayer], the same as the snaps opened from the fons tab. With another app in
 * front or the screen off the sound plays on ([ScreenPlayback]); going back stops it.
 */
@UnstableApi
class VideoPlayerActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    private val c get() = (application as App).container
    private lateinit var player: ExoPlayer
    private var playback: ScreenPlayback? = null
    private var error by mutableStateOf<String?>(null)
    private var title by mutableStateOf("")
    private var controlsVisible by mutableStateOf(true)
    private var speed by mutableStateOf(1.0f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Going back closes the player at once, like every other screen (AppRoot.kt).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val path = intent.getStringExtra(EXTRA_PATH) ?: return finish()

        player = AppPlayer.build(this, DefaultMediaSourceFactory(c.mediaDataSourceFactory))
        playback = ScreenPlayback(this, player, VideoPlayerActivity::class.java)
        player.addListener(object : Player.Listener {
            // The speed set here is also the speed the next video starts at (owner, 2026-12-31: set in the player, not in temperatio).
            override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
                speed = playbackParameters.speed
                lifecycleScope.launch { c.settings.setVideoSpeed(playbackParameters.speed) }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // Paused from the notification or by another app, maybe with this screen not in front.
                if (!isPlaying) savePosition()
            }

            override fun onPlayerError(e: PlaybackException) {
                savePosition()
                error = ErrorText.of(e)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                title = mediaItem?.mediaMetadata?.title?.toString() ?: ""
                error = null
                mediaItem?.let { lifecycleScope.launch { c.repository.recordPlay(it.mediaId) } }
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION || reason == Player.DISCONTINUITY_REASON_SEEK) {
                    oldPosition.mediaItem?.let { item ->
                        if (oldPosition.mediaItemIndex != newPosition.mediaItemIndex) {
                            lifecycleScope.launch { c.repository.savePosition(item.mediaId, oldPosition.positionMs, 0) }
                        }
                    }
                }
            }
        })

        lifecycleScope.launch {
            try {
                val file = c.repository.get(path) ?: throw dev.nguekwang.vnitas.core.UserError("File not found. Refresh the list")
                val siblings = c.repository.siblings(file)
                val at = siblings.indexOfFirst { it.path == path }.coerceAtLeast(0)
                val from = (at - 200).coerceAtLeast(0)
                val window = if (siblings.isEmpty()) listOf(file) else siblings.subList(from, (from + 400).coerceAtMost(siblings.size))
                val items = window.map { MediaItems.playable(c, it, withSubtitles = true) }
                val index = window.indexOfFirst { it.path == path }.coerceAtLeast(0)
                val pos = c.repository.position(path)
                player.setMediaItems(items, index, pos)
                speed = c.settings.current().videoSpeed
                player.setPlaybackSpeed(speed)
                player.prepare()
                player.play()
            } catch (e: Exception) {
                error = ErrorText.of(e)
            }
        }
        lifecycleScope.launch {
            while (isActive) {
                delay(5000)
                if (player.isPlaying) savePosition()
            }
        }

        setContent {
            VNITASTheme {
                Box(Modifier.fillMaxSize().background(Ground)) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            AppPlayer.view(ctx, this@VideoPlayerActivity.player, onControls = { controlsVisible = it }, onFullscreen = { setFullscreen(it) })
                        },
                    )
                    if (controlsVisible) {
                        ViewerBar(title) { SpeedButton(speed) { player.setPlaybackSpeed(it) } }
                    }
                    error?.let { msg ->
                        Column(
                            Modifier.align(Alignment.Center).clip(MaterialTheme.shapes.extraLarge).background(Ground).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Filled.Warning, null, tint = LightGray)
                            Text(msg, color = LightGray, textAlign = dev.nguekwang.vnitas.ui.common.alignFor(msg))
                            FillButton(onClick = {
                                error = null
                                player.prepare()
                                player.play()
                            }) { Icon(Icons.Filled.Refresh, "Retry") }
                        }
                    }
                }
            }
        }
    }

    private fun setFullscreen(full: Boolean) {
        requestedOrientation = if (full) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val ctl = WindowInsetsControllerCompat(window, window.decorView)
        if (full) {
            ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            ctl.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun savePosition() {
        val item = player.currentMediaItem ?: return
        val pos = player.currentPosition
        val dur = player.duration.takeIf { it != C.TIME_UNSET } ?: 0
        c.appScope.launch { c.repository.savePosition(item.mediaId, pos, dur) }
    }

    override fun onStop() {
        savePosition()
        if (isFinishing) player.pause()
        super.onStop()
    }

    override fun onDestroy() {
        playback?.let {
            savePosition()
            it.close()
            player.release()
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PATH = "path"
    }
}
