package dev.nguekwang.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import androidx.media3.common.util.UnstableApi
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
 * Opens the snaps the way the fons tab does and draws the screen (build/screens/snaps/): the
 * newest snap first, with the same top bar as horrea's viewers.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = App::class)
class SnapViewerShotTest {

    @Test
    fun opensNewestSnapAndDraws() {
        val context = RuntimeEnvironment.getApplication()
        val dir = Snaps.dir(context)
        dir.listFiles()?.forEach { it.delete() }
        val bmp = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        File(dir, "SNAP_20261231_100000.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        File(dir, "SNAP_20261231_100100.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }

        val controller = Robolectric.buildActivity(SnapViewerActivity::class.java).setup()
        val view = controller.get().window.decorView
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(50)
        }
        val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(shot))
        val out = File("build/screens/snaps").apply { mkdirs() }
        File(out, "photo.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals(2, Snaps.list(context).size)
        controller.pause().stop().destroy()
    }
}
