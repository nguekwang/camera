package dev.nguekwang.camera

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ShutterFlashTest {
    private fun activity(): Activity {
        val activity = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Camera)
        activity.setContentView(R.layout.activity_main)
        return activity
    }

    /** The white covers the whole window, on top of every other view, and is hidden until a picture is taken. */
    @Test
    fun coversWholeScreenAndStartsHidden() {
        val activity = activity()
        val flash = ShutterFlash(activity)
        val content = activity.findViewById<FrameLayout>(android.R.id.content)
        assertSame(flash.view, content.getChildAt(content.childCount - 1))
        assertEquals(FrameLayout.LayoutParams.MATCH_PARENT, flash.view.layoutParams.width)
        assertEquals(FrameLayout.LayoutParams.MATCH_PARENT, flash.view.layoutParams.height)
        assertEquals(View.GONE, flash.view.visibility)
        assertEquals(0xFFF3F3F3.toInt(), (flash.view.background as ColorDrawable).color)
    }

    /** It lights up when fired, then fades and hides again, without sound or vibration. */
    @Test
    fun firesThenHides() {
        val activity = activity()
        val flash = ShutterFlash(activity)
        flash.fire()
        assertEquals(View.VISIBLE, flash.view.visibility)
        assertEquals(1f, flash.view.alpha)
        assertFalse(flash.view.isSoundEffectsEnabled)
        assertFalse(flash.view.isHapticFeedbackEnabled)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ShutterFlash.HOLD_MS + ShutterFlash.FADE_MS + 100))
        assertEquals(View.GONE, flash.view.visibility)
    }
}
