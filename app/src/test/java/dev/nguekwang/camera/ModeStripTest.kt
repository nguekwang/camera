package dev.nguekwang.camera

import android.app.Activity
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ModeStripTest {
    /** With the side padding set in onSizeChanged, the row kept its first width and was cut off in the middle until a scroll. */
    @Test
    fun rowCoversAllIconsBeforeAnyScroll() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val strip = ModeStrip(activity)
        strip.setItems(
            listOf(
                ModeStrip.Item(R.drawable.ic_mode_photo, R.string.mode_photo),
                ModeStrip.Item(R.drawable.ic_mode_snap, R.string.mode_snap),
                ModeStrip.Item(R.drawable.ic_mode_video, R.string.mode_video),
                ModeStrip.Item(R.drawable.ic_mode_audio, R.string.mode_audio),
            ), 0
        )
        val parent = FrameLayout(activity)
        parent.addView(
            strip,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT),
        )
        activity.setContentView(parent)
        ShadowLooper.idleMainLooper()
        val row = strip.getChildAt(0) as LinearLayout
        val first = row.getChildAt(0)
        val last = row.getChildAt(row.childCount - 1)
        val gap = (last.layoutParams as LinearLayout.LayoutParams).marginEnd
        // The row holds both side paddings and every icon, so nothing is cut off.
        assertEquals(last.right + gap + row.paddingRight, row.width)
        // The selected (first) icon sits in the middle of the strip before any scroll.
        val firstCenter = (first.left + first.right) / 2 - strip.scrollX
        assertEquals(strip.width / 2.0, firstCenter.toDouble(), 2.0)
    }
}
