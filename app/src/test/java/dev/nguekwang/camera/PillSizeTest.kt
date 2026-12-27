package dev.nguekwang.camera

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** The toggle, the selected mode and the four buttons are one and the same pill. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h780dp-xxhdpi")
class PillSizeTest {
    @Test
    fun everyPillHasTheSameSize() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.Theme_Camera)
        activity.setContentView(R.layout.activity_main)
        val strip = activity.findViewById<ModeStrip>(R.id.mode_strip)
        strip.setItems(
            listOf(
                ModeStrip.Item(R.drawable.ic_mode_photo, R.string.mode_photo),
                ModeStrip.Item(R.drawable.ic_mode_video, R.string.mode_video),
                ModeStrip.Item(R.drawable.ic_mode_audio, R.string.mode_audio),
            ), 0
        )
        activity.findViewById<android.widget.ImageButton>(R.id.event_button).setImageResource(R.drawable.ic_event_done)
        val root = activity.findViewById<View>(android.R.id.content)
        val w = (360 * activity.resources.displayMetrics.density).toInt()
        val h = (780 * activity.resources.displayMetrics.density).toInt()
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, w, h)
        ShadowLooper.idleMainLooper()

        val res = activity.resources
        val pw = res.getDimensionPixelSize(R.dimen.pill_width)
        val ph = res.getDimensionPixelSize(R.dimen.pill_height)
        val selected = (strip.getChildAt(0) as LinearLayout).getChildAt(0)
        val pills = listOf(
            activity.findViewById<View>(R.id.save_toggle),
            selected,
            activity.findViewById(R.id.event_button),
            activity.findViewById(R.id.folder_button),
            activity.findViewById(R.id.shutter_button),
            activity.findViewById(R.id.lens_button),
        )
        pills.forEach {
            assertEquals("width of ${res.getResourceEntryName(it.id.takeIf { id -> id != View.NO_ID } ?: R.id.mode_strip)}", pw, it.width)
            assertEquals("height", ph, it.height)
        }
        // The three buttons of the bottom row fit on a 360dp-wide screen.
        val lens = activity.findViewById<View>(R.id.lens_button)
        val row = activity.findViewById<View>(R.id.shutter_row)
        assert(lens.right <= row.width) { "the right button is cut off" }

        System.getenv("PILL_PREVIEW")?.let { path ->
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            File(path).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
