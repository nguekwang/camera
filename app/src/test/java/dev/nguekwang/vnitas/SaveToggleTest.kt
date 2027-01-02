package dev.nguekwang.vnitas

import android.app.Activity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SaveToggleTest {
    @Test
    fun tapSwitchesBetweenSnapAndSave() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val toggle = SaveToggle(activity)
        val seen = mutableListOf<Boolean>()
        toggle.onChanged = { seen += it }
        assertFalse(toggle.snap)
        toggle.performClick()
        assertTrue(toggle.snap)
        toggle.performClick()
        assertFalse(toggle.snap)
        assertEquals(listOf(true, false), seen)
    }

    /** The symbol is what a tap turns to: the snap mark while saving, the folder while snapping. */
    @Test
    fun showsWhatATapTurnsTo() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val toggle = SaveToggle(activity)
        fun shown() = shadowOf(toggle.drawable).createdFromResId
        assertEquals(R.drawable.ic_mode_snap, shown())
        toggle.performClick()
        assertEquals(R.drawable.ic_save_folder, shown())
    }

    @Test
    fun disabledToggleDoesNotSwitch() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val toggle = SaveToggle(activity)
        toggle.isEnabled = false
        toggle.performClick()
        assertFalse(toggle.snap)
    }
}
