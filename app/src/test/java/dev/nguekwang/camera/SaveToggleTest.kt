package dev.nguekwang.camera

import android.app.Activity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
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

    @Test
    fun disabledToggleDoesNotSwitch() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val toggle = SaveToggle(activity)
        toggle.isEnabled = false
        toggle.performClick()
        assertFalse(toggle.snap)
    }
}
