package dev.nguekwang.vnitas.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.App
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the whole app with the bottom bar: the horrea tab on each sub tab, and the temperatio tab. Images go to build/screens/. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = dev.nguekwang.vnitas.App::class)
class TabsShotTest {

    private fun shoot(name: String, start: String, row: Int = 0) {
        horreaRow.intValue = row
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent {
            val context = LocalContext.current
            val app = context.applicationContext as App
            val player = remember { PlayerConnection(context) }
            AppRoot(app.container, player, MutableStateFlow(false), MutableStateFlow(null), start = start)
        }
        val view = activity.window.decorView
        repeat(40) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(100)
            // Robolectric does not always lay out again after a recomposition; do it by hand.
            view.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(view.width, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(view.height, android.view.View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, view.width, view.height)
            shadowOf(Looper.getMainLooper()).idle()
        }
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = File("build/screens").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        controller.pause().stop().destroy()
    }

    @Test fun videos() = shoot("horrea-videos", "horrea", 0)
    @Test fun music() = shoot("horrea-music", "horrea", 1)
    @Test fun photos() = shoot("horrea-photos", "horrea", 2)
    @Test fun files() = shoot("horrea-files", "horrea", 3)
    @Test fun officina() = shoot("tab-officina", "studio")
    @Test fun settings() = shoot("tab-temperatio", "temperatio")
}
