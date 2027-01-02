package dev.nguekwang.vnitas.ui.video

import android.content.Context
import android.content.res.ColorStateList
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nguekwang.vnitas.R
import dev.nguekwang.vnitas.ui.common.TimeText
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import kotlin.math.hypot
import kotlinx.coroutines.delay
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import dev.nguekwang.vnitas.ui.common.AppDropdownMenu
import dev.nguekwang.vnitas.ui.common.AppMenuItem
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
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.RepeatModeUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.PlayerView
import dev.nguekwang.vnitas.ui.theme.LightGray

/**
 * The one video player look used everywhere a video is watched: the snaps opened from the fons
 * tab and the videos in horrea (owner, 2026-12-31: "the same UI and UX across the app"). Both
 * build their player and its view here, and both put [SpeedButton] in their top bar.
 */
@UnstableApi
object AppPlayer {
    /** The speeds offered by [SpeedButton]. */
    val SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    /** What is played: with this Android pauses it when another app starts to play. */
    val SOUND: AudioAttributes =
        AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()

    /** A player that skips 10 seconds back and forward and pauses when headphones come out. */
    fun build(context: Context, sources: MediaSource.Factory? = null): ExoPlayer =
        ExoPlayer.Builder(context)
            .apply { if (sources != null) setMediaSourceFactory(sources) }
            .setAudioAttributes(SOUND, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

    /**
     * The player's controls: previous, 10 s back, play, 10 s forward, next, then shuffle and
     * repeat (the same two the music player has) and the time bar. While paused, a pinch zooms
     * the picture ([ZoomPlayerView]); [onZoomed] tells whether it is zoomed.
     */
    fun view(
        context: Context,
        player: Player,
        onControls: (Boolean) -> Unit,
        onFullscreen: ((Boolean) -> Unit)? = null,
        onZoomed: (Boolean) -> Unit = {},
    ): PlayerView =
        ZoomPlayerView(context, onZoomed).apply {
            this.player = player
            // Behind the picture: the ground (#333333), not Media3's pure black.
            setShutterBackgroundColor(0xFF333333.toInt())
            setShowPreviousButton(true)
            setShowNextButton(true)
            setShowRewindButton(true)
            setShowFastForwardButton(true)
            setShowShuffleButton(true)
            setRepeatToggleModes(RepeatModeUtil.REPEAT_TOGGLE_MODE_ALL or RepeatModeUtil.REPEAT_TOGGLE_MODE_ONE)
            setShowSubtitleButton(true)
            if (onFullscreen != null) setFullscreenButtonClickListener { onFullscreen(it) }
            setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { onControls(it == android.view.View.VISIBLE) })
            // Only the controls: the picture, artwork and photos inside the player keep their colors.
            findViewById<View>(androidx.media3.ui.R.id.exo_controller)?.let { noPureWhite(it) }
            findViewById<ComposeView>(R.id.player_time)?.setContent { VNITASTheme { PlayerTime(player) } }
        }

    /**
     * Media3's symbols and time bar are pure white in its own files. Pure white is not used in
     * the app (owner, 2026-12-31), so every symbol is tinted light gray 3 (#F3F3F3) (shuffle and
     * repeat use the app's own solid symbols, res/drawable/exo_styled_controls_*), and the time bar is light gray on
     * dark gray (#666666). The text comes from res/values/media3_colors.xml.
     */
    private fun noPureWhite(view: View) {
        when (view) {
            is DefaultTimeBar -> view.apply {
                setPlayedColor(LIGHT)
                setScrubberColor(LIGHT)
                setBufferedColor(DARK)
                setUnplayedColor(DARK)
                setAdMarkerColor(DARK)
                setPlayedAdMarkerColor(DARK)
            }
            is ImageView -> view.imageTintList = ColorStateList.valueOf(LIGHT)
            is ViewGroup -> for (i in 0 until view.childCount) noPureWhite(view.getChildAt(i))
        }
    }

    private val LIGHT = 0xFFF3F3F3.toInt()
    private val DARK = 0xFF666666.toInt()
}

/**
 * The player's view, with the picture zoomed while the player is paused (owner, 2027-01-02):
 * pinch to zoom (1x to 5x) and drag to move the zoomed picture, as [dev.nguekwang.vnitas.ui.photo.ZoomableImage]
 * does for photos. A tap still shows and hides the controls. Playing again, or another video,
 * returns to 1x.
 */
@UnstableApi
private class ZoomPlayerView(context: Context, private val onZoomed: (Boolean) -> Unit) : PlayerView(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var scale = 1f
    private var shiftX = 0f
    private var shiftY = 0f

    /** This gesture zooms or moves the picture; the controls no longer get it. */
    private var mine = false
    private var startX = 0f
    private var startY = 0f
    private var fingers = 0
    private var lastX = 0f
    private var lastY = 0f
    private var lastSpan = 0f

    private val reset = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) unzoom()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = unzoom()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        player?.addListener(reset)
    }

    override fun onDetachedFromWindow() {
        player?.removeListener(reset)
        super.onDetachedFromWindow()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            mine = false
            startX = ev.x
            startY = ev.y
        }
        if (!mine) {
            val take = player?.isPlaying == false && when (action) {
                MotionEvent.ACTION_POINTER_DOWN -> true
                MotionEvent.ACTION_MOVE -> scale > 1f && hypot(ev.x - startX, ev.y - startY) > slop
                else -> false
            }
            if (!take) return super.dispatchTouchEvent(ev)
            mine = true
            fingers = 0
            parent?.requestDisallowInterceptTouchEvent(true)
            val cancel = MotionEvent.obtain(ev).apply { this.action = MotionEvent.ACTION_CANCEL }
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
        }
        // The middle of the fingers that stay down, and how far they are from it.
        val lifted = if (action == MotionEvent.ACTION_POINTER_UP) ev.actionIndex else -1
        var n = 0
        var x = 0f
        var y = 0f
        for (i in 0 until ev.pointerCount) if (i != lifted) {
            x += ev.getX(i)
            y += ev.getY(i)
            n++
        }
        x /= n
        y /= n
        var span = 0f
        for (i in 0 until ev.pointerCount) if (i != lifted) span += hypot(ev.getX(i) - x, ev.getY(i) - y)
        span /= n
        if (action == MotionEvent.ACTION_MOVE && n == fingers) {
            zoom(if (n > 1 && lastSpan > 0f) scale * span / lastSpan else scale, shiftX + x - lastX, shiftY + y - lastY)
        }
        fingers = n
        lastX = x
        lastY = y
        lastSpan = span
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            mine = false
            onZoomed(scale > 1f)
        }
        return true
    }

    private fun unzoom() {
        if (scale == 1f) return
        zoom(1f, 0f, 0f)
        onZoomed(false)
    }

    /** The frame with the picture: it has the picture's shape, so zoomed it first fills the view and then moves in it. */
    private fun zoom(to: Float, x: Float, y: Float) {
        val picture = findViewById<View>(androidx.media3.ui.R.id.exo_content_frame) ?: return
        scale = to.coerceIn(1f, 5f)
        val roomX = ((picture.width * scale - width) / 2f).coerceAtLeast(0f)
        val roomY = ((picture.height * scale - height) / 2f).coerceAtLeast(0f)
        shiftX = x.coerceIn(-roomX, roomX)
        shiftY = y.coerceIn(-roomY, roomY)
        picture.scaleX = scale
        picture.scaleY = scale
        picture.translationX = shiftX
        picture.translationY = shiftY
    }
}

/**
 * Position and length in the player's bottom bar (exo_player_control_view.xml), with the
 * app's one time part [TimeText], in place of Media3's own time texts.
 */
@Composable
private fun PlayerTime(player: Player) {
    var position by remember { mutableLongStateOf(0L) }
    var length by remember { mutableLongStateOf(0L) }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            length = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            delay(TIME_TICK_MS)
        }
    }
    val style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold)
    Row(verticalAlignment = Alignment.CenterVertically) {
        TimeText(position, Modifier.padding(horizontal = 4.dp), style, LightGray)
        Text("·", style = style, color = LightGray)
        TimeText(length, Modifier.padding(horizontal = 4.dp), style, LightGray)
    }
}

/** How often [PlayerTime] reads the player. */
private const val TIME_TICK_MS = 200L

/** The speed mark with the current speed; a tap opens the list of [AppPlayer.SPEEDS]. */
@UnstableApi
@Composable
fun SpeedButton(speed: Float, onPick: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Icon(Icons.Filled.Speed, "Playback speed", tint = LightGray)
            Text(" ${speed}x", color = LightGray)
        }
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            AppPlayer.SPEEDS.forEach { v ->
                AppMenuItem(onClick = { open = false; onPick(v) }, selected = v == speed) { Text("${v}x") }
            }
        }
    }
}
