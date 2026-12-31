package dev.nguekwang.camera.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Environment
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.nguekwang.camera.App
import dev.nguekwang.camera.ui.local.LocalScreen
import dev.nguekwang.camera.ui.theme.UnitasTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import dev.nguekwang.camera.data.local.StorageAccess
import java.io.File

/**
 * Draws the device-files screen without a device: before access is given, a
 * folder, and a folder with two entries selected. Images go to build/screens/.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = dev.nguekwang.camera.App::class)
class LocalScreenShotTest {

    private fun shoot(name: String, path: String? = null, selection: Set<String> = emptySet()): Bitmap {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent {
            UnitasTheme {
                val context = LocalContext.current
                val nav = rememberNavController()
                val scope = rememberCoroutineScope()
                val actions = remember {
                    val app = context.applicationContext as App
                    Actions(app.container, PlayerConnection(context), nav, context, scope, SnackbarHostState())
                }
                NavHost(nav, startDestination = "local") { composable("local") { LocalScreen(actions, path, selection) } }
            }
        }
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(100) }
        val view = activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = File("build/screens").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        controller.pause().stop().destroy()
        return bmp
    }

    private fun makeFiles(): File {
        @Suppress("DEPRECATION")
        val root = Environment.getExternalStorageDirectory()
        root.mkdirs()
        listOf("DCIM/Camera/20261227_101500.jpg", "Download/manual.pdf", "Music/song.mp3", "Movies/clip.mp4", "Documents/notes.txt")
            .forEach { File(root, it).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(2048)) } }
        File(root, "Pictures").mkdirs()
        File(root, "memo.txt").writeText("hello")
        File(root, "video.mp4").writeBytes(ByteArray(5_000_000))
        root.walkTopDown().forEach { it.setLastModified(1_798_000_000_000L) }
        return root
    }

    @Test fun beforeAccess() {
        StorageAccess.grantedForTest = false
        shoot("local-1-no-access")
    }

    @Test fun folder() {
        StorageAccess.grantedForTest = true
        shoot("local-2-volumes")
        shoot("local-3-folder", makeFiles().absolutePath)
    }

    @Test fun selected() {
        StorageAccess.grantedForTest = true
        val root = makeFiles()
        shoot("local-4a-nosel", root.absolutePath)
        val bmp = shoot("local-4-selected", root.absolutePath, setOf(File(root, "Music").absolutePath, File(root, "memo.txt").absolutePath))
        assertTrue(bmp.width > 0)
    }
}
