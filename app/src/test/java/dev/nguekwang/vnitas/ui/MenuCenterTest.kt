package dev.nguekwang.vnitas.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material3.Icon
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import dev.nguekwang.vnitas.ui.common.AppMenuItem
import dev.nguekwang.vnitas.ui.theme.Ground
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Menu entries: the symbol sits in the middle across (AGENTS.md: center both ways). Image in build/screens/. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = android.app.Application::class)
class MenuCenterTest {
    @Test
    fun symbolIsCentered() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent {
            VNITASTheme {
                Column(Modifier.width(200.dp).background(Ground)) {
                    AppMenuItem(onClick = {}) { Icon(Icons.Filled.SortByAlpha, null) }
                }
            }
        }
        repeat(10) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(50) }
        val view = activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File("build/screens").apply { mkdirs() }.let { File(it, "menu-center.png") }
            .outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // The column is 200dp (400px at xhdpi) wide; the light symbol pixels must sit around x = 200px.
        var minX = Int.MAX_VALUE; var maxX = -1
        for (y in 0 until minOf(bmp.height, 300)) for (x in 0 until 400) {
            val p = bmp.getPixel(x, y)
            if ((p shr 16 and 0xFF) > 0xC0 && (p shr 8 and 0xFF) > 0xC0 && (p and 0xFF) > 0xC0) {
                minX = minOf(minX, x); maxX = maxOf(maxX, x)
            }
        }
        assertTrue("symbol not drawn", maxX >= 0)
        assertEquals(200f, (minX + maxX) / 2f, 4f)
        controller.pause().stop().destroy()
    }
}
