package dev.nguekwang.vnitas.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.fragment.app.FragmentActivity
import dev.nguekwang.vnitas.ui.common.ConfirmDialog
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Nothing see-through (owner, 2026-12-31): a dialog leaves the screen behind it as it is. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = android.app.Application::class)
class NoDimDialogTest {
    @Test
    fun dialogHasNoShadeBehind() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent { VNITASTheme { ConfirmDialog(Icons.Filled.Delete, "photo.jpg", onDismiss = {}) {} } }
        repeat(10) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(50) }
        val dialog = ShadowDialog.getLatestDialog()
        assertNotNull(dialog)
        val attrs = dialog.window!!.attributes
        assertEquals(0, attrs.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        assertTrue(attrs.dimAmount == 0f)
        val view = dialog.window!!.decorView
        if (view.width > 0 && view.height > 0) {
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            val out = File("build/screens").apply { mkdirs() }
            File(out, "dialog-no-dim.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            // No symbol in its own black (the check mark once was).
            var black = 0
            for (y in 0 until bmp.height) for (x in 0 until bmp.width) if (bmp.getPixel(x, y) == 0xFF000000.toInt()) black++
            assertEquals(0, black)
        }
        controller.pause().stop().destroy()
    }
}
