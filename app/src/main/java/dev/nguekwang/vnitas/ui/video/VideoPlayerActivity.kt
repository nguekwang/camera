package dev.nguekwang.vnitas.ui.video

import dev.nguekwang.vnitas.ui.common.NoticeSnackbar
import dev.nguekwang.vnitas.ui.common.Viewer
import dev.nguekwang.vnitas.ui.common.ViewerChrome
import dev.nguekwang.vnitas.ui.common.ViewerError
import dev.nguekwang.vnitas.ui.common.ViewerLoading
import dev.nguekwang.vnitas.ui.common.swipeSideways
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.PlayerConnection
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.data.db.MediaFile
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.media3.ui.PlayerControlView
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.*
import android.content.pm.ActivityInfo
import android.content.Context
import dev.nguekwang.vnitas.Fixed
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
 * come from [AppPlayer], the same as the snaps opened from the fons tab; the list it moves
 * through, the row over the picture, the details, the file menu, waiting and failing are the
 * photo viewer's ([Viewer], [ViewerChrome]). A swipe to the left or right goes to the next or
 * previous video, as in the snaps. With another app in front or the screen off the sound plays
 * on ([ScreenPlayback]); going back stops it.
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

    /** The videos of the list by path, and the one being watched. */
    private var files: Map<String, MediaFile> = emptyMap()
    private var current by mutableStateOf<MediaFile?>(null)

    /** Waiting for the list or for the next part of the video. */
    private var waiting by mutableStateOf(true)

    /** The details are open: the controls stay until they are closed. */
    private var infoOpen by mutableStateOf(false)
    private var view: PlayerView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

            override fun onPlaybackStateChanged(playbackState: Int) {
                waiting = playbackState == Player.STATE_BUFFERING
            }

            override fun onPlayerError(e: PlaybackException) {
                savePosition()
                error = ErrorText.of(e)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                title = mediaItem?.mediaMetadata?.title?.toString() ?: ""
                current = files[mediaItem?.mediaId]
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
                val (query, at) = Viewer.list(c, intent.getIntExtra(EXTRA_QUERY, 0), intent.getIntExtra(EXTRA_INDEX, -1), path, MediaKind.VIDEO)
                val from = (at - 200).coerceAtLeast(0)
                val window = c.repository.list(query.copy(limit = from + 400)).drop(from).take(400)
                    .takeIf { list -> list.any { it.path == path } } ?: listOf(file)
                files = window.associateBy { it.path }
                val items = window.map { MediaItems.playable(c, it, withSubtitles = true) }
                val index = window.indexOfFirst { it.path == path }
                val pos = c.repository.position(path)
                player.setMediaItems(items, index, pos)
                speed = c.settings.current().videoSpeed
                player.setPlaybackSpeed(speed)
                player.prepare()
                player.play()
            } catch (e: Exception) {
                waiting = false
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
                val scope = rememberCoroutineScope()
                val snackbar = remember { SnackbarHostState() }
                val nav = rememberNavController()
                val actions = remember { Actions(c, PlayerConnection(this), nav, this, scope, snackbar) }
                Box(
                    Modifier.fillMaxSize().background(Ground)
                        .swipeSideways(enabled = true, own = { at -> view?.let { AppPlayer.onTimeBar(it, at.y) } == true }) {
                            if (it > 0) player.seekToNextMediaItem() else player.seekToPreviousMediaItem()
                        },
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            AppPlayer.view(ctx, this@VideoPlayerActivity.player, onControls = { controlsVisible = it }, onFullscreen = { setFullscreen(it) })
                                .also { view = it }
                        },
                        update = { it.controllerShowTimeoutMs = if (infoOpen) 0 else PlayerControlView.DEFAULT_SHOW_TIMEOUT_MS },
                    )
                    if (waiting && error == null) ViewerLoading()
                    error?.let { msg ->
                        ViewerError(Icons.Filled.Warning, "Cannot play", msg) {
                            error = null
                            player.prepare()
                            player.play()
                        }
                    }
                    ViewerChrome(actions, current, controlsVisible, title, onInfo = { infoOpen = it }, onChanged = { dropIfGone() }) {
                        SpeedButton(speed) { player.setPlaybackSpeed(it) }
                    }
                    // Only failures of the file menu show here (AGENTS.md: a success is not announced).
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) { NoticeSnackbar(it) }
                }
            }
        }
    }

    /** After the file menu: a video that was renamed, moved or deleted leaves the list, and the next one plays. */
    private fun dropIfGone() {
        val id = player.currentMediaItem?.mediaId ?: return
        lifecycleScope.launch {
            if (c.repository.get(id) != null || player.currentMediaItem?.mediaId != id) return@launch
            if (player.mediaItemCount <= 1) finish() else player.removeMediaItem(player.currentMediaItemIndex)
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

        /** The list the video was opened from ([dev.nguekwang.vnitas.ui.QueryHolder]) and where it is in it; both may be left out. */
        const val EXTRA_QUERY = "query"
        const val EXTRA_INDEX = "index"
    }
}
