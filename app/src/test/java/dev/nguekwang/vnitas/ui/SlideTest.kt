package dev.nguekwang.vnitas.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.OwnClock
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** The back gesture moves the upper screen with the finger, and letting go early brings it back. Images go to build/screens/. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = App::class)
class SlideTest {
    private val openPlayer = MutableStateFlow(false)

    private val clock = OwnClock()

    private val scratch = Canvas(Bitmap.createBitmap(800, 1720, Bitmap.Config.ARGB_8888))

    /** Lets [times] frames pass, 16 ms each, laid out and drawn as on a phone: a slide starts only once it is drawn. */
    private fun settle(view: View, times: Int = 40) = repeat(times) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        clock.frame()
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(5)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(view.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(view.height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, view.width, view.height)
        view.draw(scratch)
    }

    /** A finger from the edge to the middle of the screen, told to the app on every frame as on a phone. */
    private fun drag(view: View, back: OnBackPressedDispatcher, edge: Int) {
        back.dispatchOnBackStarted(BackEventCompat(0f, 500f, 0f, edge))
        settle(view) // The screen under is ready before the finger moves on, also on a busy computer.
        for (i in 1..30) {
            settle(view, 1)
            back.dispatchOnBackProgressed(BackEventCompat(i * 400f / 30, 500f, i * 0.5f / 30, edge))
        }
        settle(view)
    }

    private fun draw(view: View, name: String): Bitmap {
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File("build/screens").apply { mkdirs() }.resolve("slide-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    /** Are the pixels of [still], moved by [dx], the same in [now]? */
    private fun same(now: Bitmap, still: Bitmap, dx: Int): Boolean {
        for (y in 0 until still.height step 3) for (x in maxOf(0, -dx) until minOf(still.width, still.width - dx) step 3) {
            if (now.getPixel(x + dx, y) != still.getPixel(x, y)) return false
        }
        return true
    }

    @Test fun backFollowsTheFinger() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent(clock.recomposer) {
            val context = LocalContext.current
            val player = remember { PlayerConnection(context) }
            AppRoot((context.applicationContext as App).container, player, openPlayer, MutableStateFlow(null), start = "temperatio")
        }
        val view = activity.window.decorView
        settle(view, 80)
        val under = draw(view, "under")
        openPlayer.value = true
        settle(view, 80)
        val upper = draw(view, "upper")
        assertFalse(same(upper, under, 0))

        val back = activity.onBackPressedDispatcher
        for ((edge, way) in listOf(BackEventCompat.EDGE_LEFT to 1, BackEventCompat.EDGE_RIGHT to -1)) {
            drag(view, back, edge)
            val half = draw(view, "half-$edge")
            // A frame behind the finger at most: 30 of the 800 pixels.
            assertTrue("the upper screen is half way out, edge $edge", (-30..30).any { same(half, upper, way * view.width / 2 + it) })
            back.dispatchOnBackCancelled()
            settle(view)
            assertTrue("it came back, edge $edge", same(draw(view, "cancelled-$edge"), upper, 0))
        }

        drag(view, back, BackEventCompat.EDGE_LEFT)
        back.onBackPressed()
        settle(view)
        assertTrue("the screen under is back", same(draw(view, "done"), under, 0))
        clock.stop()
        controller.pause().stop().destroy()
    }
}
