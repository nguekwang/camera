package dev.nguekwang.vnitas.ui.video

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The paused picture is zoomed by a pinch and moved by a drag; a tap is still the controls' (owner, 2027-01-02). */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = dev.nguekwang.vnitas.App::class)
class AppPlayerZoomTest {

    private fun event(view: View, action: Int, vararg at: Pair<Float, Float>) {
        val props = Array(at.size) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(at.size) { MotionEvent.PointerCoords().apply { x = at[it].first; y = at[it].second; pressure = 1f; size = 1f } }
        val now = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(now, now, action, at.size, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
        view.dispatchTouchEvent(e)
        e.recycle()
    }

    @Test
    fun pinchZoomsThePausedPicture() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val player = AppPlayer.build(activity)
        var zoomed = false
        var controls = false
        val view = AppPlayer.view(activity, player, onControls = { controls = it }, onZoomed = { zoomed = it })
        activity.setContentView(FrameLayout(activity).apply { addView(view, ViewGroup.LayoutParams(-1, -1)) })
        shadowOf(Looper.getMainLooper()).idle()
        val picture = view.findViewById<View>(androidx.media3.ui.R.id.exo_content_frame)
        val second = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        val secondUp = MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

        // Two fingers 200 px apart go to 400 px apart: twice as large.
        event(view, MotionEvent.ACTION_DOWN, 300f to 800f)
        event(view, second, 300f to 800f, 500f to 800f)
        event(view, MotionEvent.ACTION_MOVE, 200f to 800f, 600f to 800f)
        event(view, secondUp, 200f to 800f, 600f to 800f)
        event(view, MotionEvent.ACTION_UP, 200f to 800f)
        assertEquals(2f, picture.scaleX, 0.01f)
        assertEquals(2f, picture.scaleY, 0.01f)
        assertTrue(zoomed)

        // One finger moves the zoomed picture, no further than its edge.
        event(view, MotionEvent.ACTION_DOWN, 400f to 800f)
        event(view, MotionEvent.ACTION_MOVE, 500f to 800f)
        event(view, MotionEvent.ACTION_MOVE, 5000f to 800f)
        event(view, MotionEvent.ACTION_UP, 5000f to 800f)
        assertEquals(picture.width / 2f, picture.translationX, 0.01f)

        // A tap is not a zoom: it shows or hides the controls as before.
        val before = controls
        event(view, MotionEvent.ACTION_DOWN, 400f to 800f)
        event(view, MotionEvent.ACTION_UP, 400f to 800f)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(!before, controls)
        assertEquals(2f, picture.scaleX, 0.01f)

        // Pinched together it is back at 1x, in the middle.
        event(view, MotionEvent.ACTION_DOWN, 100f to 800f)
        event(view, second, 100f to 800f, 700f to 800f)
        event(view, MotionEvent.ACTION_MOVE, 390f to 800f, 410f to 800f)
        event(view, MotionEvent.ACTION_CANCEL, 390f to 800f, 410f to 800f)
        assertEquals(1f, picture.scaleX, 0.01f)
        assertEquals(0f, picture.translationX, 0.01f)
        assertFalse(zoomed)
        player.release()
    }
}
