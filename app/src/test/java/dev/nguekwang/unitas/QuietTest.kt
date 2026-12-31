package dev.nguekwang.unitas

import android.app.Activity
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class QuietTest {
    /** Every view on the camera screen makes no sound, no vibration and no press animation. */
    @Test
    fun cameraScreenIsQuiet() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Unitas)
        activity.setContentView(R.layout.activity_main)
        activity.window.decorView.quiet()
        all(activity.window.decorView).forEach {
            assertFalse(it.toString(), it.isSoundEffectsEnabled)
            assertFalse(it.toString(), it.isHapticFeedbackEnabled)
            assertNull(it.toString(), it.stateListAnimator)
        }
    }

    /** The press ripple of the theme is transparent. */
    @Test
    fun themeHasNoRipple() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Unitas)
        val value = TypedValue()
        activity.theme.resolveAttribute(androidx.appcompat.R.attr.colorControlHighlight, value, true)
        assertEquals(0, value.data)
    }

    private fun all(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
}
