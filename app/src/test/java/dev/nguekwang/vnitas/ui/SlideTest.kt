package dev.nguekwang.vnitas.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.BackEventCompat
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.App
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
// The package named here is no real one: a configuration of its own gives this test a fresh copy of
// Compose. Compose keeps its frame schedule per process, and one left over from another test stops
// every later recomposition, so the second screen would never open.
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = App::class, instrumentedPackages = ["slidetest.own.sandbox"])
class SlideTest {
    private val openPlayer = MutableStateFlow(false)

    /**
     * Lets time pass. After another Compose test in the same process, state changes are not
     * announced by themselves and Robolectric does not always lay out again, so both are done by hand.
     */
    private fun settle(view: View, times: Int = 12) = repeat(times) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        Thread.sleep(20)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(view.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(view.height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, view.width, view.height)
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
        activity.setContent {
            val context = LocalContext.current
            val player = remember { PlayerConnection(context) }
            AppRoot((context.applicationContext as App).container, player, openPlayer, MutableStateFlow(null), start = "temperatio")
        }
        val view = activity.window.decorView
        settle(view, 40)
        val under = draw(view, "under")
        openPlayer.value = true
        settle(view, 40)
        val upper = draw(view, "upper")
        assertFalse(same(upper, under, 0))

        val back = activity.onBackPressedDispatcher
        for ((edge, way) in listOf(BackEventCompat.EDGE_LEFT to 1, BackEventCompat.EDGE_RIGHT to -1)) {
            back.dispatchOnBackStarted(BackEventCompat(0f, 500f, 0f, edge))
            settle(view, 3)
            back.dispatchOnBackProgressed(BackEventCompat(400f, 500f, 0.5f, edge))
            settle(view)
            val half = draw(view, "half-$edge")
            assertTrue("the upper screen is half way out, edge $edge", same(half, upper, way * view.width / 2))
            back.dispatchOnBackCancelled()
            settle(view)
            assertTrue("it came back, edge $edge", same(draw(view, "cancelled-$edge"), upper, 0))
        }

        back.dispatchOnBackStarted(BackEventCompat(0f, 500f, 0f, BackEventCompat.EDGE_LEFT))
        settle(view, 3)
        back.dispatchOnBackProgressed(BackEventCompat(400f, 500f, 0.5f, BackEventCompat.EDGE_LEFT))
        settle(view)
        back.onBackPressed()
        settle(view)
        assertTrue("the screen under is back", same(draw(view, "done"), under, 0))
        controller.pause().stop().destroy()
    }
}
