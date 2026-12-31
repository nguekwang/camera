package dev.nguekwang.camera

import android.app.Activity
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ModeStripPositionTest {
    /** The mode strip stays at the same height on screen in audio mode and in the other modes. */
    @Test
    fun stripDoesNotMoveBetweenModes() {
        assertEquals(top(R.id.mode_strip, audio = false, recording = false), top(R.id.mode_strip, audio = true, recording = false))
    }

    /** Starting a recording hides the toggle and the strip, shows the time there, and moves nothing. */
    @Test
    fun recordingShowsTimeInPlaceOfStrip() {
        for (audio in listOf(false, true)) {
            assertEquals(top(R.id.shutter_row, audio, recording = false), top(R.id.shutter_row, audio, recording = true))
            assertEquals(top(R.id.preview_frame, false, recording = false), top(R.id.preview_frame, false, recording = true))
        }
        val area = top(R.id.controls_area, audio = false, recording = true)
        val time = top(R.id.rec_timer_row, audio = false, recording = true)
        assert(time >= area) { "time $time is above the controls area $area" }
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
        activity.findViewById<View>(R.id.mode_controls).visibility =
            if (recording) View.INVISIBLE else View.VISIBLE
        show(R.id.preview_frame, !audio)
        show(R.id.toggle_row, true)
        show(R.id.shutter_row, true)
        show(R.id.audio_panel, audio)
        ShadowLooper.idleMainLooper()
        val location = IntArray(2)
        activity.findViewById<View>(id).getLocationInWindow(location)
        return location[1]
    }
}
