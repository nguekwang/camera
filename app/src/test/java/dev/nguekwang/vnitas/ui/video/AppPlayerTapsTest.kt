package dev.nguekwang.vnitas.ui.video

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Taps on the player's picture (owner, 2027-01-02): one shows or hides the controls, two on the
 * right half go 10 seconds on, every further one 10 more, on the left half back; the controls
 * stay as they were before the first tap. With the controls shown or hidden.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = dev.nguekwang.vnitas.App::class)
class AppPlayerTapsTest {
    private var clock = SystemClock.uptimeMillis()

    private fun idle() = repeat(3) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20)) }

    /** [times] taps 100 ms apart at [x] of the width, a quarter down the picture (no control is there). */
    private fun tap(view: View, x: Float, times: Int) {
        clock += 1000
        repeat(times) {
            clock += 100
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                MotionEvent.obtain(clock, clock, action, view.width * x, view.height * 0.25f, 0).let { view.dispatchTouchEvent(it); it.recycle() }
            }
            idle()
        }
    }

    @Test fun tapsMoveTheVideo() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val player = AppPlayer.build(activity)
        player.setMediaItems(listOf(MediaItem.fromUri("file:///none/a.mp4")))
        val view: PlayerView = AppPlayer.view(activity, player, onControls = {})
        activity.setContentView(FrameLayout(activity).apply { addView(view, ViewGroup.LayoutParams(-1, -1)) })
        idle()

        for (shown in listOf(false, true)) {
            if (shown) view.showController() else view.hideController()
            idle()
            player.seekTo(60_000)

            tap(view, 0.75f, 1)
            assertEquals("one tap, controls $shown", 60_000L, player.currentPosition)
            assertEquals("one tap turns the controls, from $shown", !shown, view.isControllerFullyVisible)
            tap(view, 0.75f, 1)
            assertEquals(shown, view.isControllerFullyVisible)

            tap(view, 0.75f, 2)
            assertEquals("two taps right, controls $shown", 70_000L, player.currentPosition)
            assertEquals("controls after two taps, from $shown", shown, view.isControllerFullyVisible)
            tap(view, 0.75f, 4)
            assertEquals("four taps right, controls $shown", 100_000L, player.currentPosition)
            tap(view, 0.25f, 3)
            assertEquals("three taps left, controls $shown", 80_000L, player.currentPosition)
            assertEquals("controls after three taps, from $shown", shown, view.isControllerFullyVisible)
        }
        player.seekTo(5_000)
        tap(view, 0.25f, 2)
        assertEquals("not before the start", 0L, player.currentPosition)
        player.release()
    }
}
