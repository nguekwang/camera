package dev.nguekwang.camera.ui.video

import androidx.compose.material.icons.filled.*
import android.content.pm.ActivityInfo
import android.content.Context
import dev.nguekwang.camera.Fixed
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
import dev.nguekwang.camera.App
import dev.nguekwang.camera.core.ErrorText
import dev.nguekwang.camera.playback.MediaItems
import dev.nguekwang.camera.ui.theme.FonsTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import dev.nguekwang.camera.ui.theme.Ground
import dev.nguekwang.camera.ui.theme.LightGray

/**
 * Full-screen video player. Streams from B2 with Range requests through the
 * shared media cache, so seeking fetches only the needed bytes. Survives
 * rotation (configChanges in the manifest) without rebuffering.
 */
@UnstableApi
class VideoPlayerActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    private val c get() = (application as App).container
    private lateinit var player: ExoPlayer
    private var error by mutableStateOf<String?>(null)
    private var title by mutableStateOf("")
    private var controlsVisible by mutableStateOf(true)
    private var speed by mutableStateOf(1.0f)
    private var speedMenu by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val path = intent.getStringExtra(EXTRA_PATH) ?: return finish()

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(c.mediaDataSourceFactory))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(object : Player.Listener {
            // The speed set here is also the speed the next video starts at (owner, 2026-12-31: set in the player, not in Settings).
            override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
                speed = playbackParameters.speed
                lifecycleScope.launch { c.settings.setVideoSpeed(playbackParameters.speed) }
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
                val file = c.repository.get(path) ?: throw IllegalStateException("File not found. Refresh the list")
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
            FonsTheme {
                Box(Modifier.fillMaxSize().background(Ground)) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                this.player = this@VideoPlayerActivity.player
                                setShowPreviousButton(true)
                                setShowNextButton(true)
                                setShowSubtitleButton(true)
                                setShowFastForwardButton(true)
                                setShowRewindButton(true)
                                setFullscreenButtonClickListener { full -> setFullscreen(full) }
                                setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
                                    controlsVisible = v == android.view.View.VISIBLE
                                })
                            }
                        },
                    )
                    if (controlsVisible) {
                        Row(
                            Modifier.fillMaxWidth().background(Color(0x88000000)).statusBarsPadding().padding(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { finish() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = LightGray) }
                            Text(title, color = LightGray, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Box {
                                androidx.compose.material3.TextButton(onClick = { speedMenu = true }) {
                                    Icon(Icons.Filled.Speed, "Playback speed", tint = LightGray)
                                    Text(" ${speed}x", color = LightGray)
                                }
                                androidx.compose.material3.DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                                    SPEEDS.forEach { v ->
                                        androidx.compose.material3.DropdownMenuItem(
                                            text = { Text("${v}x") },
                                            onClick = { speedMenu = false; player.setPlaybackSpeed(v) },
                                            trailingIcon = { if (v == speed) Icon(Icons.Filled.Check, null) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    error?.let { msg ->
                        Column(
                            Modifier.align(Alignment.Center).background(Color(0xCC000000)).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Filled.Warning, null, tint = LightGray)
                            Text(msg, color = LightGray)
                            Button(onClick = {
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

    override fun onStart() {
        super.onStart()
        // Locked while away: close the video; the main screen below asks for the fingerprint or face.
        val lock = (application as dev.nguekwang.camera.App).container.lock
        lock.returned()
        if (lock.locked.value) finish()
    }

    override fun onStop() {
        savePosition()
        player.pause()
        super.onStop()
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PATH = "path"
        private val SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    }
}
