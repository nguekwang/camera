package dev.nguekwang.vnitas.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.Snaps
import dev.nguekwang.vnitas.ui.snaps.SnapsScreen
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws the snaps the way the fons tab opens them inside horrea (build/screens/snaps/): the
 * newest snap first, with the same top bar as horrea's viewers.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = App::class)
class SnapsShotTest {

    @Test
    fun opensNewestSnapAndDraws() {
        val app = RuntimeEnvironment.getApplication() as App
        val dir = Snaps.dir(app)
        dir.listFiles()?.forEach { it.delete() }
        val bmp = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        File(dir, "SNAP_20261231_100000.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        File(dir, "SNAP_20261231_100100.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var back = false
        controller.get().setContent { VNITASTheme { SnapsScreen(app.container, onBack = { back = true }) } }
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(50)
        }
        val view = controller.get().window.decorView
        val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(shot))
        val out = File("build/screens/snaps").apply { mkdirs() }
        File(out, "photo.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals(2, Snaps.list(app).size)
        controller.get().onBackPressedDispatcher.onBackPressed()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(true, back)
        controller.pause().stop().destroy()
    }
}
