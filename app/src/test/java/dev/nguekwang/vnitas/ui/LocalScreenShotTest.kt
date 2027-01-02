package dev.nguekwang.vnitas.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Environment
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.OwnClock
import dev.nguekwang.vnitas.ui.video.VideoPlayerActivity
import dev.nguekwang.vnitas.ui.local.LocalScreen
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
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
import dev.nguekwang.vnitas.data.local.StorageAccess
import java.io.File

/**
 * Draws the device-files screen without a device: before access is given, a
 * folder, and a folder with two entries selected. Images go to build/screens/.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = dev.nguekwang.vnitas.App::class)
class LocalScreenShotTest {

    private fun shoot(
        name: String, path: String? = null, selection: Set<String> = emptySet(), tapDp: Float? = null, tapXDp: Float? = null,
        screen: (@androidx.compose.runtime.Composable () -> Unit)? = null,
    ): Bitmap {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val clock = OwnClock()
        fun settle() = repeat(20) {
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            clock.frame()
            activity.window.decorView.let { v ->
                v.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(v.width, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(v.height, android.view.View.MeasureSpec.EXACTLY),
                )
                v.layout(0, 0, v.width, v.height)
            }
            Thread.sleep(50)
        }
        activity.setContent(clock.recomposer) {
            VNITASTheme {
                val context = LocalContext.current
                val nav = rememberNavController()
                val scope = rememberCoroutineScope()
                val actions = remember {
                    val app = context.applicationContext as App
                    Actions(app.container, PlayerConnection(context), nav, context, scope, SnackbarHostState())
                }
                NavHost(nav, startDestination = "local") { composable("local") { screen?.invoke() ?: LocalScreen(actions, path, selection) } }
            }
        }
        settle()
        val view = activity.window.decorView
        if (tapDp != null) {
            val y = tapDp * view.resources.displayMetrics.density
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val e = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), action, tapXDp?.let { it * view.resources.displayMetrics.density } ?: (view.width / 2f), y, 0)
                view.dispatchTouchEvent(e)
                shadowOf(Looper.getMainLooper()).idle()
            }
            settle()
        }
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = File("build/screens").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        controller.pause().stop().destroy()
        clock.stop()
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

    /** A song played halfway: the entry to go on at the top, and the line on its picture. */
    @Test fun playedFolder() {
        StorageAccess.grantedForTest = true
        val dir = File(makeFiles(), "Music")
        val c = ApplicationProvider.getApplicationContext<App>().container
        kotlinx.coroutines.runBlocking { c.repository.savePosition(File(dir, "song.mp3").absolutePath, 90_000, 180_000) }
        shoot("local-5-played", dir.absolutePath)
    }

    /** Tapping the only row of a folder: videos and music stay in the app, a PDF goes to the app the user picks. */
    @Test fun tapStaysInTheApp() {
        StorageAccess.grantedForTest = true
        val root = makeFiles()
        File(root, "Download/manual.pdf").let { it.copyTo(File(root, "Pdf/manual.pdf"), overwrite = true) }
        val app = shadowOf(ApplicationProvider.getApplicationContext<App>())
        fun opened(folder: String): android.content.Intent? {
            while (app.nextStartedActivity != null) Unit
            shoot("local-6-tap-$folder", File(root, folder).absolutePath, tapDp = ROW_DP)
            return app.nextStartedActivity
        }
        val video = opened("Movies")!!
        assertEquals(VideoPlayerActivity::class.java.name, video.component?.className)
        assertEquals(File(root, "Movies/clip.mp4").absolutePath, video.getStringExtra(VideoPlayerActivity.EXTRA_PATH))
        assertNull(opened("Music"))
        // Text stays in the app too (the document editor); a file of zero bytes is not text.
        // This test's screen has no editor page: the tap asks for it and nothing outside starts.
        val asked = runCatching { opened("Documents") }
        assertEquals(true, asked.exceptionOrNull()?.message?.contains("doc/file?path="))
        assertNull(app.nextStartedActivity)
        assertEquals("hello", dev.nguekwang.vnitas.studio.DocStore.textOf(File(root, "memo.txt")))
        assertNull(dev.nguekwang.vnitas.studio.DocStore.textOf(File(root, "Documents/notes.txt")))
        assertNull(dev.nguekwang.vnitas.studio.DocStore.textOf(File(root, "Pdf/manual.pdf")))
        assertEquals(true, runCatching { opened("Pdf") }.exceptionOrNull()?.message?.contains("pdf?path="))
        assertNull(app.nextStartedActivity)
    }

    /** The app's own folder picker: the top of the storage, then the folder a tap goes into, which is the one taken. */
    @Test fun folderPicker() {
        StorageAccess.grantedForTest = true
        val root = makeFiles()
        var picked: File? = null
        fun picker(start: String?): @androidx.compose.runtime.Composable () -> Unit = {
            androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                dev.nguekwang.vnitas.ui.files.FolderPicker(start) { picked = it }
            }
        }
        shoot("local-7-folder-picker", screen = picker(null))
        // The symbol at the right end of the thin row takes the folder shown.
        shoot("local-8-folder-picked", tapDp = TOOLS_DP, tapXDp = 376f, screen = picker(root.path))
        assertEquals(root, picked)
    }

    private companion object {
        /** The middle of the first row, under the row of symbols. */
        const val ROW_DP = 90f

        /** The middle of the row of symbols. */
        const val TOOLS_DP = 24f
    }
}
