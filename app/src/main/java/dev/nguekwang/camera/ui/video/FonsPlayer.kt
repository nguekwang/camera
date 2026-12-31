package dev.nguekwang.camera.ui.video

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.RepeatModeUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.ui.PlayerView
import dev.nguekwang.camera.ui.theme.LightGray

/**
 * The one video player look used everywhere a video is watched: the snaps opened from the fons
 * tab and the videos in horrea (owner, 2026-12-31: "the same UI and UX across the app"). Both
 * build their player and its view here, and both put [SpeedButton] in their top bar.
 */
@UnstableApi
object FonsPlayer {
    /** The speeds offered by [SpeedButton]. */
    val SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    /** A player that skips 10 seconds back and forward and pauses when headphones come out. */
    fun build(context: Context, sources: MediaSource.Factory? = null): ExoPlayer =
        ExoPlayer.Builder(context)
            .apply { if (sources != null) setMediaSourceFactory(sources) }
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

    /**
     * The player's controls: previous, 10 s back, play, 10 s forward, next, then shuffle and
     * repeat (the same two the music player has) and the time bar.
     */
    fun view(context: Context, player: Player, onControls: (Boolean) -> Unit, onFullscreen: ((Boolean) -> Unit)? = null): PlayerView =
        PlayerView(context).apply {
            this.player = player
            setShowPreviousButton(true)
            setShowNextButton(true)
            setShowRewindButton(true)
            setShowFastForwardButton(true)
            setShowShuffleButton(true)
            setRepeatToggleModes(RepeatModeUtil.REPEAT_TOGGLE_MODE_ALL or RepeatModeUtil.REPEAT_TOGGLE_MODE_ONE)
            setShowSubtitleButton(true)
            if (onFullscreen != null) setFullscreenButtonClickListener { onFullscreen(it) }
            setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { onControls(it == android.view.View.VISIBLE) })
        }
}

/** The speed mark with the current speed; a tap opens the list of [FonsPlayer.SPEEDS]. */
@UnstableApi
@Composable
fun SpeedButton(speed: Float, onPick: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Icon(Icons.Filled.Speed, "Playback speed", tint = LightGray)
            Text(" ${speed}x", color = LightGray)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            FonsPlayer.SPEEDS.forEach { v ->
                DropdownMenuItem(
                    text = { Text("${v}x") },
                    onClick = { open = false; onPick(v) },
                    trailingIcon = { if (v == speed) Icon(Icons.Filled.Check, null) },
                )
            }
        }
    }
}
