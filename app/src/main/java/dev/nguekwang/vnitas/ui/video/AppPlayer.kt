package dev.nguekwang.vnitas.ui.video

import android.content.Context
import android.content.res.ColorStateList
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.view.Gravity
import android.graphics.Typeface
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
import kotlin.math.abs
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
     * The player's view. Its controls are the time bar, shuffle and repeat (the same two the
     * music player has), subtitles and full screen; they show while paused. The rest is done on
     * the picture itself ([ZoomPlayerView]): a tap plays and pauses, taps that follow each other
     * skip 10 s, a swipe to the left or right calls [onSwipe] with +1 or -1 (the next or previous
     * in the player's list unless given), and while paused a pinch zooms ([onZoomed] tells
     * whether it is zoomed).
     */
    fun view(
        context: Context,
        player: Player,
        onControls: (Boolean) -> Unit,
        onFullscreen: ((Boolean) -> Unit)? = null,
        onZoomed: (Boolean) -> Unit = {},
        onSwipe: (Int) -> Unit = { if (it > 0) player.seekToNextMediaItem() else player.seekToPreviousMediaItem() },
    ): PlayerView =
        ZoomPlayerView(context, onZoomed, onSwipe).apply {
            this.player = player
            // Behind the picture: the ground (#333333), not Media3's pure black.
            setShutterBackgroundColor(0xFF333333.toInt())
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
 * does for photos. Playing again, or another video, returns to 1x.
 *
 * There are no buttons to play, skip or change the video (owner, 2027-01-02). One tap plays or
 * pauses; the controls that are left show while paused and go when it plays. Taps that follow
 * each other on one half of the picture skip, as in YouTube: the second tap and each one after
 * it goes 10 seconds back (left half) or forward (right half), and the sum so far ("10s",
 * "20s"...) shows on that half until the taps stop; the first tap's play or pause is undone.
 * A swipe to the left or right calls [onSwipe] with +1 or -1, unless the picture is zoomed
 * (then it moves the picture) or the finger started on a control.
 */
@UnstableApi
private class ZoomPlayerView(
    context: Context,
    private val onZoomed: (Boolean) -> Unit,
    private val onSwipe: (Int) -> Unit,
) : PlayerView(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val swipeLimit = 64 * resources.displayMetrics.density

    /** This gesture was a swipe; the rest of it is nobody's. */
    private var swiped = false

    /** Whether it was set to play before the last tap, to undo that tap when it turns out to start a skip. */
    private var playedBeforeTap = false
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

    /** The last tap: when, and on which half (-1 left, 1 right; 0 on a control, which is not a skip). */
    private var tapTime = 0L
    private var tapSide = 0
    private var downSide = 0
    private var skips = 0
    private val hideSkipped = Runnable {
        skips = 0
        skipped.visibility = GONE
        controllerAutoShow = true
        if (player?.playWhenReady == false) showController()
    }
    /** The first tap's controls may still be fading in when the second one hides them: hidden again once they are in. */
    private val hideAgain = Runnable { if (skips > 0) hideController() }
    private val skipped: TextView by lazy {
        val d = resources.displayMetrics.density
        TextView(context).apply {
            setTextColor(0xFFF3F3F3.toInt())
            textSize = 14f
            typeface = Typeface.create(typeface, Typeface.BOLD)
            setBackgroundResource(R.drawable.zoom_label)
            setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
            visibility = GONE
            val frame = overlayFrameLayout ?: this@ZoomPlayerView
            frame.addView(this, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
    }

    /** Whether the finger is on one of the controls (a button or the time bar): their taps are theirs. */
    private fun onControl(ev: MotionEvent): Boolean {
        val here = IntArray(2).also { getLocationInWindow(it) }
        val x = here[0] + ev.x
        val y = here[1] + ev.y
        val at = IntArray(2)
        fun hit(v: View): Boolean {
            if (v.visibility != VISIBLE) return false
            if (v is ViewGroup) return (0 until v.childCount).any { hit(v.getChildAt(it)) }
            if (!v.isClickable && v !is DefaultTimeBar) return false
            v.getLocationInWindow(at)
            return x >= at[0] && x < at[0] + v.width && y >= at[1] && y < at[1] + v.height
        }
        return findViewById<View>(androidx.media3.ui.R.id.exo_controller)?.let { hit(it) } == true
    }

    /** One more skip of the player's 10 seconds to [side], and the sum shown on that half. */
    private fun skip(side: Int) {
        val p = player ?: return
        // The controls stay away while skipping, also when paused (pausing and seeking would bring them back).
        controllerAutoShow = false
        if (skips == 0) p.playWhenReady = playedBeforeTap
        if (side < 0) p.seekBack() else p.seekForward()
        skips++
        hideController()
        removeCallbacks(hideAgain)
        postDelayed(hideAgain, 300)
        val step = (if (side < 0) p.seekBackIncrement else p.seekForwardIncrement) / 1000
        skipped.text = context.getString(R.string.skipped_seconds, skips * step)
        skipped.translationX = side * width / 4f
        skipped.visibility = VISIBLE
        removeCallbacks(hideSkipped)
        postDelayed(hideSkipped, SKIP_SHOWN_MS)
    }

    /** A tap on the picture: play or pause, and the controls are there while paused. */
    override fun performClick(): Boolean {
        val p = player ?: return false
        playedBeforeTap = p.playWhenReady
        val playing = p.playWhenReady && p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED
        if (playing) {
            p.pause()
            showController()
        } else {
            // Prepares or starts from the beginning when that is needed.
            androidx.media3.common.util.Util.handlePlayButtonAction(p)
            hideController()
        }
        return true
    }

    private fun cancelControls(ev: MotionEvent) {
        val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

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
        removeCallbacks(hideSkipped)
        removeCallbacks(hideAgain)
        if (skips > 0) hideSkipped.run()
        super.onDetachedFromWindow()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            mine = false
            swiped = false
            startX = ev.x
            startY = ev.y
            downSide = if (onControl(ev)) 0 else if (ev.x < width / 2f) -1 else 1
        }
        if (swiped) return true
        if (!mine && action == MotionEvent.ACTION_MOVE && ev.pointerCount == 1 && downSide != 0 && scale == 1f) {
            val dx = ev.x - startX
            if (abs(dx) > swipeLimit && abs(dx) > 2 * abs(ev.y - startY)) {
                swiped = true
                cancelControls(ev)
                onSwipe(if (dx < 0) 1 else -1)
                return true
            }
        }
        if (!mine && action == MotionEvent.ACTION_UP) {
            val tap = hypot(ev.x - startX, ev.y - startY) <= slop && ev.eventTime - ev.downTime < ViewConfiguration.getLongPressTimeout()
            val side = if (tap) downSide else 0
            val within = if (skips > 0) SKIP_SHOWN_MS else ViewConfiguration.getDoubleTapTimeout().toLong()
            val follows = side != 0 && side == tapSide && within > ev.eventTime - tapTime
            tapSide = side
            tapTime = ev.eventTime
            if (follows) {
                cancelControls(ev)
                skip(side)
                return true
            }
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
            cancelControls(ev)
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

/** How long the skipped seconds stay after the last tap, and how long the next tap still adds to them. */
private const val SKIP_SHOWN_MS = 800L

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
