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
import dev.nguekwang.vnitas.R
import dev.nguekwang.vnitas.ui.common.SwipeDownToClose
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
 * Full-screen video player: the screen of the video in [VideoDock], which holds the player.
 * Survives rotation (configChanges in the manifest) without rebuffering. The controls
 * come from [AppPlayer], the same as the snaps opened from the fons tab. With another app in
 * front or the screen off the sound plays on ([ScreenPlayback]). Swiped down, the screen goes
 * and the video plays on in the bar above the tabs; going back ends the video.
 */
@UnstableApi
class VideoPlayerActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    private val dock get() = (application as App).container.video
    private var player: Player? = null
    private var controlsVisible by mutableStateOf(true)

    /** Swiped down: the video is left playing. */
    private var lowered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Without a path (the bar, the notification) it opens on the video that is under way.
        intent.getStringExtra(EXTRA_PATH)?.let { dock.open(it) }
        val player = dock.player ?: return finish()
        this.player = player
        dock.raise()

        setContent {
            VNITASTheme {
                SwipeDownToClose(onSwipe = ::lower, overViews = true) {
                    Box(Modifier.fillMaxSize().background(Ground)) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                AppPlayer.view(ctx, player, onControls = { controlsVisible = it }, onFullscreen = { setFullscreen(it) })
                            },
                        )
                        if (controlsVisible) {
                            ViewerBar(dock.title) { SpeedButton(dock.speed) { player.setPlaybackSpeed(it) } }
                        }
                        dock.error?.let { msg ->
                            Column(
                                Modifier.align(Alignment.Center).clip(MaterialTheme.shapes.extraLarge).background(Ground).padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(Icons.Filled.Warning, null, tint = LightGray)
                                Text(msg, color = LightGray, textAlign = dev.nguekwang.vnitas.ui.common.alignFor(msg))
                                FillButton(onClick = { dock.retry() }) { Icon(Icons.Filled.Refresh, "Retry") }
                            }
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

    /** The screen slides away downward, the way the finger went, and the video plays on in the bar. */
    private fun lower() {
        if (lowered || isFinishing) return
        lowered = true
        dock.lower()
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.slide_stay, R.anim.slide_down)
            finish()
        } else {
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_stay, R.anim.slide_down)
        }
    }

    /** Going back ends the video, at once: this screen is destroyed only some time later. */
    override fun finish() {
        if (!lowered && dock.player === player) dock.close()
        super.finish()
    }

    override fun onStop() {
        if (dock.player === player) dock.savePosition()
        super.onStop()
    }

    override fun onDestroy() {
        // Closed by Android, not by the user: the video is still there, so the bar shows it.
        if (!isFinishing && player != null && dock.player === player) dock.lower()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PATH = "path"
    }
}
