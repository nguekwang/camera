package dev.nguekwang.unitas.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.unitas.App
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws every screen that used to have a top app bar, to see that none is left. Images go to build/screens/top/. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = dev.nguekwang.unitas.App::class)
class NoTopBarShotTest {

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
        repeat(30) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(100)
            view.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(view.width, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(view.height, android.view.View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, view.width, view.height)
            shadowOf(Looper.getMainLooper()).idle()
        }
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = File("build/screens/top").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        controller.pause().stop().destroy()
    }

    @Test fun settings() = shoot("settings", "temperatio")
    @Test fun videos() = shoot("horrea-videos", "horrea", 0)
    @Test fun music() = shoot("horrea-music", "horrea", 1)
    @Test fun photos() = shoot("horrea-photos", "horrea", 2)
    @Test fun files() = shoot("horrea-files", "horrea", 3)
    @Test fun root() = shoot("root", "root")
    @Test fun remote() = shoot("remote", "remote")
    @Test fun github() = shoot("github", "github")
    @Test fun browse() = shoot("browse", "browse?path=")
    @Test fun downloads() = shoot("downloads", "downloads")
    @Test fun cleanup() = shoot("cleanup", "cleanup/dup")
    @Test fun recent() = shoot("list-recent", "list/recent")
    @Test fun tracks() = shoot("tracks", "tracks/album/x")
    @Test fun nowPlaying() = shoot("nowplaying", "nowplaying")
}
