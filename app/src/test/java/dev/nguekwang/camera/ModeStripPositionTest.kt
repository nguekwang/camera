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
        assertEquals(stripTop(audio = false, timer = false), stripTop(audio = true, timer = true))
        assertEquals(stripTop(audio = false, timer = true), stripTop(audio = true, timer = true))
    }

    /** Lays out activity_main with the views MainActivity.showAudioScreen shows for the mode. */
    private fun stripTop(audio: Boolean, timer: Boolean): Int {
        val activity = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get()
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat)
        activity.setContentView(R.layout.activity_main)
        fun show(id: Int, visible: Boolean) {
            activity.findViewById<View>(id).visibility = if (visible) View.VISIBLE else View.GONE
        }
        // The photo mode keeps the timer's space (INVISIBLE), video and audio show it.
        activity.findViewById<View>(R.id.rec_timer_row).visibility = if (timer) View.VISIBLE else View.INVISIBLE
        show(R.id.preview_frame, !audio)
        show(R.id.toggle_row, true)
        show(R.id.shutter_row, true)
        show(R.id.audio_panel, audio)
        ShadowLooper.idleMainLooper()
        val location = IntArray(2)
        activity.findViewById<View>(R.id.mode_strip).getLocationInWindow(location)
        return location[1]
    }
}
