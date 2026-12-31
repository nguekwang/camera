package dev.nguekwang.media.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Screenshot
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.util.UnstableApi
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.nguekwang.media.App
import dev.nguekwang.media.ui.lock.AppLock
import dev.nguekwang.media.ui.lock.LockScreen
import dev.nguekwang.media.ui.settings.SettingsScreen
import dev.nguekwang.media.ui.theme.B2MediaTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the lock screen and the B2 settings without a device. Images go to build/screens/. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = dev.nguekwang.media.App::class)
class LockAndSettingsShotTest {

    private fun shoot(name: String, content: @androidx.compose.runtime.Composable (FragmentActivity) -> Unit) {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent { B2MediaTheme { content(activity) } }
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(100) }
        val view = activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = File("build/screens").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        controller.pause().stop().destroy()
    }

    @Test fun lockScreen() = shoot("lock") { LockScreen(it, AppLock()) }

    @Test fun settings() = shoot("settings-b2") { activity ->
        val context = LocalContext.current
        val nav = rememberNavController()
        val scope = rememberCoroutineScope()
        val actions = remember {
            val app = context.applicationContext as App
            Actions(app.container, PlayerConnection(context), nav, context, scope, SnackbarHostState())
        }
        NavHost(nav, startDestination = "s") { composable("s") { SettingsScreen(actions) } }
    }

    /** The whole settings screen, with the camera's two folder rows that fons adds (CameraApp). */
    @Config(qualifiers = "w400dp-h2400dp-xhdpi")
    @Test fun settingsWithCameraFolders() {
        val noop: (android.app.Activity) -> Unit = {}
        dev.nguekwang.media.Host.folders = listOf(
            dev.nguekwang.media.Host.Folder(Icons.Filled.CreateNewFolder, "Save folder", { "Internal storage/DCIM/fons" }, noop),
            dev.nguekwang.media.Host.Folder(Icons.Filled.Screenshot, "Shots", { null }, noop),
        )
        try {
            settingsShot("settings-camera-folders")
        } finally {
            dev.nguekwang.media.Host.folders = emptyList()
        }
    }

    /** The banner for a failed sync: what went wrong, then what to do, and no retry button. */
    @Test fun syncFailureBanner() = shoot("settings-sync-failure") {
        androidx.compose.material3.Surface {
            androidx.compose.foundation.layout.Column {
                dev.nguekwang.media.ui.common.ErrorBanner(dev.nguekwang.media.core.ErrorText.sync(java.net.UnknownHostException()))
                dev.nguekwang.media.ui.common.ErrorBanner(dev.nguekwang.media.core.ErrorText.sync(dev.nguekwang.media.core.ApiException(401, "unauthorized", "")))
            }
        }
    }

    /** A folder played part way: the continue row on top (file and where it stopped), and a bar on each played file. */
    @Config(qualifiers = "w400dp-h900dp-xhdpi")
    @Test fun folderContinue() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<App>()
        kotlinx.coroutines.runBlocking {
            val files = (1..4).map { n ->
                dev.nguekwang.media.data.db.MediaFile(
                    path = "Live/part$n.mp4", fileId = "id$n", name = "part$n.mp4", parent = "Live", ext = "mp4", kind = 1,
                    size = 700_000_000L, contentType = "video/mp4", modified = 1798684800000, sha1 = null, syncGen = 1,
                )
            }
            app.container.db.files().upsert(files)
            app.container.db.userData().savePosition(dev.nguekwang.media.data.db.PlaybackPosition("Live/part1.mp4", 3_000_000, 3_600_000, 1798684800000))
            app.container.db.userData().savePosition(dev.nguekwang.media.data.db.PlaybackPosition("Live/part2.mp4", 1_234_000, 3_600_000, 1798684900000))
        }
        shoot("folder-continue") { activity ->
            val context = LocalContext.current
            val nav = rememberNavController()
            val scope = rememberCoroutineScope()
            val actions = remember {
                Actions(app.container, PlayerConnection(context), nav, context, scope, SnackbarHostState())
            }
            NavHost(nav, startDestination = "s") { composable("s") { dev.nguekwang.media.ui.files.BrowseScreen(actions, "Live") } }
        }
    }

    private fun settingsShot(name: String) = shoot(name) { activity ->
        val context = LocalContext.current
        val nav = rememberNavController()
        val scope = rememberCoroutineScope()
        val actions = remember {
            val app = context.applicationContext as App
            Actions(app.container, PlayerConnection(context), nav, context, scope, SnackbarHostState())
        }
        NavHost(nav, startDestination = "s") { composable("s") { SettingsScreen(actions) } }
    }
}
