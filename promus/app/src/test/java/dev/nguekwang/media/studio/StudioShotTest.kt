package dev.nguekwang.media.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.media.App
import dev.nguekwang.media.ui.Actions
import dev.nguekwang.media.ui.PlayerConnection
import dev.nguekwang.media.ui.theme.B2MediaTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the studio screens without a device. Images go to build/screens/. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = App::class)
class StudioShotTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun shoot(name: String, waits: Int = 40, content: @Composable (Actions) -> Unit): Bitmap {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        activity.actionBar?.hide()
        activity.setContent {
            B2MediaTheme {
              androidx.compose.material3.Surface(color = androidx.compose.ui.graphics.Color.Black) {
                val ctx = LocalContext.current
                val nav = rememberNavController()
                val scope = rememberCoroutineScope()
                val actions = remember {
                    val app = ctx.applicationContext as App
                    Actions(app.container, PlayerConnection(ctx), nav, ctx, scope, SnackbarHostState())
                }
                NavHost(nav, startDestination = "s") { composable("s") { content(actions) } }
              }
            }
        }
        repeat(waits) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(100) }
        val view = activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = File("build/screens").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        controller.pause().stop().destroy()
        return bmp
    }

    private fun picture(): Project {
        val p = ProjectStore(context, StudioKind.IMAGE).create("Poster")
        val base = ImageOps.blank(1080, 1350, Color.WHITE)
        val c = Canvas(base)
        c.drawCircle(540f, 600f, 300f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E88E5.toInt() })
        val top = ImageOps.blank(1080, 1350)
        Canvas(top).drawRect(200f, 1000f, 880f, 1150f, Paint().apply { color = 0xFFFB8C00.toInt() })
        ImageDocIo.save(p, 1080, 1350, listOf(Layer(base), Layer(top)))
        return p
    }

    @Test fun studioList() {
        picture()
        assertTrue(shoot("studio-list") { StudioScreen(it) }.width > 0)
    }

    @Test fun imageEditor() {
        val p = picture()
        shoot("studio-image", waits = 150) { ImageEditorScreen(it, p.meta.id) }
    }

    @Test fun musicEditor() {
        val p = ProjectStore(context, StudioKind.MUSIC).create("Song")
        var s = Song.starter()
        listOf(0 to 72, 4 to 76, 8 to 79, 12 to 76).forEach { (step, pitch) -> s = SongEdit.toggle(s, 1, step, pitch, 2) }
        SongIo.save(p, s)
        shoot("studio-music") { MusicEditorScreen(it, p.meta.id) }
    }

    @Test fun movieEditor() {
        val img = picture()
        val p = ProjectStore(context, StudioKind.VIDEO).create("Movie")
        val name = MovieIo.ownName("png")
        File(p.dir, name).outputStream().use { ImageDocIo.render(img)!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
        MovieIo.save(p, Movie(clips = listOf(Clip(name, image = true, text = "Hello"), Clip(name, image = true, durationMs = 5000))))
        shoot("studio-movie") { MovieEditorScreen(it, p.meta.id) }
    }
}
