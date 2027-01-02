package dev.nguekwang.vnitas.ui

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.App
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * A swipe down closes the music player; a short one, or one up, does not. On SDK 34: run on 35 after the
 * other screen tests there, the screen does not change with its state and the test fails.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi", application = App::class)
class PlayerSwipeTest {

    private fun step(ms: Long) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    }

    private fun settle() = repeat(20) { step(100); Thread.sleep(20) }

    private fun swipe(view: View, dp: Int) {
        val x = view.width / 2f
        val y = view.height * 0.4f
        val end = y + dp * view.resources.displayMetrics.density
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, at: Float) {
            MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, at, 0).let { view.dispatchTouchEvent(it); it.recycle() }
            step(16)
        }
        send(MotionEvent.ACTION_DOWN, y)
        for (i in 1..10) send(MotionEvent.ACTION_MOVE, y + (end - y) * i / 10)
        send(MotionEvent.ACTION_UP, end)
        settle()
    }

    /** The notification's tap asks for horrea and the player at once, maybe from another tab. */
    @Test fun opensOverATabAskedForWithIt() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val openPlayer = MutableStateFlow(false)
        val openTab = MutableStateFlow<String?>(null)
        var bar = true
        controller.get().setContent {
            val context = LocalContext.current
            val app = context.applicationContext as App
            val player = remember { PlayerConnection(context) }
            AppRoot(
                app.container, player, openPlayer, MutableStateFlow(null), openTab = openTab,
                onScreen = { _, shown -> bar = shown }, start = "temperatio",
            )
        }
        settle()
        openPlayer.value = true
        openTab.value = "HORREA"
        settle()
        assertEquals("tabs with the player open", false, bar)
        assertEquals("the request is taken", false, openPlayer.value)
        controller.pause().stop().destroy()
    }

    @Test fun onlyALongSwipeDownCloses() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val openPlayer = MutableStateFlow(false)
        var bar = false // The tab bar is hidden while the player is open.
        controller.get().setContent {
            val context = LocalContext.current
            val app = context.applicationContext as App
            val player = remember { PlayerConnection(context) }
            AppRoot(app.container, player, openPlayer, MutableStateFlow(null), onScreen = { _, shown -> bar = shown })
        }
        val view = controller.get().window.decorView
        settle()
        assertEquals("tabs before the player opens", true, bar)
        openPlayer.value = true
        settle()
        assertEquals("tabs with the player open", false, bar)
        swipe(view, 50)
        assertEquals("tabs after a short swipe down", false, bar)
        swipe(view, -250)
        assertEquals("tabs after a swipe up", false, bar)
        swipe(view, 250)
        assertEquals("tabs after a swipe down", true, bar)
        controller.pause().stop().destroy()
    }
}
