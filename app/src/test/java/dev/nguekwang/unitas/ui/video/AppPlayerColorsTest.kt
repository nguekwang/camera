package dev.nguekwang.unitas.ui.video

import androidx.activity.ComponentActivity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The video player has no settings (gear) button and no pure white (owner, 2026-12-31). Draws
 * the controls to build/screens/player/controls.png. A ComponentActivity, as in the app: the
 * time in the bottom bar is a ComposeView, which needs the lifecycle owner it sets.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = dev.nguekwang.unitas.App::class)
class AppPlayerColorsTest {

    @Test
    fun noGearAndNoPureWhite() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val player = AppPlayer.build(activity)
        player.setMediaItems(listOf(MediaItem.fromUri("file:///none/a.mp4"), MediaItem.fromUri("file:///none/b.mp4")))
        val view = AppPlayer.view(activity, player, onControls = {})
        view.setBackgroundColor(0xFF333333.toInt())
        activity.setContentView(FrameLayout(activity).apply { addView(view, ViewGroup.LayoutParams(-1, -1)) })
        view.showController()
        repeat(10) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }

        assertNull(view.findViewById<View>(androidx.media3.ui.R.id.exo_settings))
        val controller = view.findViewById<View>(androidx.media3.ui.R.id.exo_controller)
        val pure = mutableListOf<String>()
        fun walk(v: View) {
            if (v is TextView && v.currentTextColor or 0xFF000000.toInt() == Color.WHITE) pure += "text ${v.text}"
            if (v is ImageView && v.drawable != null && v.imageTintList == null) pure += "icon ${v.id}"
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(controller)
        assertTrue(pure.joinToString(), pure.isEmpty())

        val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(shot))
        File("build/screens/player").apply { mkdirs() }.let { out ->
            File(out, "controls.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        var white = 0
        for (y in 0 until shot.height) for (x in 0 until shot.width) if (shot.getPixel(x, y) == Color.WHITE) white++
        assertEquals(0, white)
        player.release()
    }
}
