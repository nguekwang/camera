package dev.nguekwang.vnitas

import android.app.Activity
import android.view.View
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.platform.ComposeView
import dev.nguekwang.vnitas.ui.common.SubTabs
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class FonsPositionTest {
    /** The snap/save button stays at the same height on screen in audio mode and in the other modes. */
    @Test
    fun toggleDoesNotMoveBetweenModes() {
        assertEquals(top(R.id.save_toggle, audio = false, recording = false), top(R.id.save_toggle, audio = true, recording = false))
    }

    /** Starting a recording hides the snap/save button, shows the time there, and moves nothing. */
    @Test
    fun recordingShowsTimeInPlaceOfToggle() {
        for (audio in listOf(false, true)) {
            assertEquals(top(R.id.shutter_row, audio, recording = false), top(R.id.shutter_row, audio, recording = true))
            assertEquals(top(R.id.preview_frame, false, recording = false), top(R.id.preview_frame, false, recording = true))
        }
        val area = top(R.id.controls_area, audio = false, recording = true)
        val time = top(R.id.rec_timer_row, audio = false, recording = true)
        assert(time >= area) { "time $time is above the controls area $area" }
    }

    /**
     * A 3:4 preview is as wide as the screen on the owner's phone (1080 x 2400 at 420dpi), so no line
     * of the ground shows beside it. The height is without the status bar (52dp) and the gesture bar (25dp).
     */
    @Test
    @Config(qualifiers = "w411dp-h837dp-420dpi")
    fun tallPreviewReachesBothSides() {
        val activity = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_VNITAS)
        activity.setContentView(R.layout.activity_main)
        activity.findViewById<ComposeView>(R.id.sub_tabs).setContent {
            VNITASTheme { SubTabs(0, listOf(Icons.Filled.Settings to "a", Icons.Filled.Settings to "b"), {}) }
        }
        activity.findViewById<ComposeView>(R.id.tabs).setContent { VNITASTheme { TabsBar(Tab.FONS) {} } }
        activity.findViewById<View>(R.id.audio_panel).visibility = View.GONE
        activity.findViewById<View>(R.id.snaps_button).visibility = View.VISIBLE
        activity.findViewById<RatioFrame>(R.id.ratio_frame).ratio = Ratio.TALL
        val root = activity.findViewById<View>(android.R.id.content)
        val w = 1080
        val h = (837 * activity.resources.displayMetrics.density).toInt()
        // Twice: the Compose rows are composed after the first pass.
        repeat(2) {
            ShadowLooper.idleMainLooper()
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, w, h)
        }
        assert(activity.findViewById<View>(R.id.sub_tabs).height > 0) { "the sub tabs are not laid out" }
        assert(activity.findViewById<View>(R.id.tabs).height > 0) { "the tabs are not laid out" }
        val preview = activity.findViewById<View>(R.id.preview)
        assertEquals(w, preview.width)
    }

    /** Lays out activity_main with the views MainActivity.showAudioScreen shows. */
    private fun top(id: Int, audio: Boolean, recording: Boolean): Int {
        val activity = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get()
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat)
        activity.setContentView(R.layout.activity_main)
        fun show(id: Int, visible: Boolean) {
            activity.findViewById<View>(id).visibility = if (visible) View.VISIBLE else View.GONE
        }
        show(R.id.rec_timer_row, recording)
        activity.findViewById<View>(R.id.toggle_row).visibility =
            if (recording) View.INVISIBLE else View.VISIBLE
        show(R.id.preview_frame, !audio)
        show(R.id.shutter_row, true)
        show(R.id.audio_panel, audio)
        ShadowLooper.idleMainLooper()
        val location = IntArray(2)
        activity.findViewById<View>(id).getLocationInWindow(location)
        return location[1]
    }
}
