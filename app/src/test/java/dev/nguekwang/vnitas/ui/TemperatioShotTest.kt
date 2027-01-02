package dev.nguekwang.vnitas.ui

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
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.SelfUpdate
import dev.nguekwang.vnitas.ui.temperatio.TemperatioScreen
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.PhoneAndroid
import dev.nguekwang.vnitas.data.api.GhRepo
import dev.nguekwang.vnitas.data.db.KindUsage
import dev.nguekwang.vnitas.ui.temperatio.SpaceGroup
import dev.nguekwang.vnitas.ui.temperatio.filtered
import dev.nguekwang.vnitas.ui.temperatio.kindParts
import dev.nguekwang.vnitas.ui.temperatio.repoParts
import java.io.File

/** Draws the B2 settings without a device. Images go to build/screens/. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = dev.nguekwang.vnitas.App::class)
class TemperatioShotTest {
    // Robolectric cannot tell the access by itself.
    @org.junit.Before fun access() { dev.nguekwang.vnitas.data.local.StorageAccess.grantedForTest = true }
    @org.junit.After fun reset() {
        dev.nguekwang.vnitas.data.local.StorageAccess.grantedForTest = null
        dev.nguekwang.vnitas.ui.temperatioRow.intValue = 0
    }

    private fun shoot(name: String, content: @androidx.compose.runtime.Composable (FragmentActivity) -> Unit) {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent { VNITASTheme { content(activity) } }
        // idleFor, not idle: the clock must move on for what was read to be drawn.
        repeat(20) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); Thread.sleep(50) }
        val view = activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = File("build/screens").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        controller.pause().stop().destroy()
    }


    @Test fun settings() = shoot("settings-b2") { activity ->
        val context = LocalContext.current
        val nav = rememberNavController()
        val scope = rememberCoroutineScope()
        val actions = remember {
            val app = context.applicationContext as App
            Actions(app.container, PlayerConnection(context), nav, context, scope, SnackbarHostState())
        }
        NavHost(nav, startDestination = "s") { composable("s") { TemperatioScreen(actions) } }
    }

    /** The whole temperatio tab, with the row of the local:// root. */
    @Config(qualifiers = "w400dp-h2400dp-xhdpi")
    @Test fun settingsWithCameraFolders() {
        // No folder chosen yet: local:// is the whole storage.
        settingsShot("settings-camera-folders")
    }

    /** The space, history and version sub tabs. */
    @Test fun otherSubTabs() {
        listOf("space", "history", "version").forEachIndexed { i, name ->
            dev.nguekwang.vnitas.ui.temperatioRow.intValue = i + 1
            settingsShot("settings-tab-$name")
        }
        // Until the app may read the storage, the key symbol asks for it.
        dev.nguekwang.vnitas.data.local.StorageAccess.grantedForTest = false
        dev.nguekwang.vnitas.ui.temperatioRow.intValue = 1
        settingsShot("settings-tab-space-no-access")
    }

    /** B2, GitHub and the phone in the same frame: four kinds, four repositories at most, a failure. */
    @Test fun space() = shoot("settings-space") {
        androidx.compose.material3.Surface {
            androidx.compose.foundation.layout.Column {
                val kinds = listOf(KindUsage(1, 120, 9_800_000_000), KindUsage(2, 640, 1_900_000_000), KindUsage(0, 44, 100_000_000))
                SpaceGroup(Icons.Filled.Cloud, "B2", Result.success(kindParts(kinds)))
                val repos = (1..8).map { GhRepo("me/repository-$it", "main", true, true, it * 9_000_000L) }
                SpaceGroup(Icons.Filled.Code, "GitHub", Result.success(repoParts(repos)))
                SpaceGroup(Icons.Filled.Code, "GitHub", Result.failure(dev.nguekwang.vnitas.data.api.GitHub.NoTokenException()))
                SpaceGroup(Icons.Filled.PhoneAndroid, "This device", null)
            }
        }
    }

    @Test fun historyFilters() {
        fun e(service: String, ok: Boolean, day: Int) = dev.nguekwang.vnitas.data.local.HistoryEntry(service, "connect", ok, time = "2027-01-0$day 21:00:00")
        val all = listOf(e("B2", true, 4), e("B2", false, 3), e("GitHub", false, 2), e("App", true, 1))
        fun check(vararg want: Int, got: List<dev.nguekwang.vnitas.data.local.HistoryEntry>) = org.junit.Assert.assertEquals(want.map { all[it] }, got)
        check(0, 1, 2, 3, got = filtered(all))
        check(0, 1, got = filtered(all, target = "B2"))
        check(1, 2, got = filtered(all, ok = false))
        check(1, 2, got = filtered(all, from = "2027-01-02", to = "2027-01-03"))
        check(1, got = filtered(all, target = "B2", from = "2027-01-03", to = "2027-01-03", ok = false))
    }

    @Test fun historyDays() = shoot("settings-history-days") {
        androidx.compose.material3.Surface { dev.nguekwang.vnitas.ui.temperatio.DaysPicker("2027-01-05", "2027-01-13", {}) { _, _ -> } }
    }

    @Test fun repositoriesAreNamedUpToFour() {
        fun names(n: Int) = repoParts((1..n).map { GhRepo("me/r$it", "main", true, true, it * 10L) }).map { it.name to it.bytes }
        org.junit.Assert.assertEquals(listOf("r4" to 40L, "r3" to 30L, "r2" to 20L, "r1" to 10L), names(4))
        org.junit.Assert.assertEquals(listOf("r6" to 60L, "r5" to 50L, "r4" to 40L, "3" to 60L), names(6))
    }

    /** The version area in each state after a tap. */
    @Test fun updateArea() = shoot("settings-update") {
        androidx.compose.material3.Surface {
            androidx.compose.foundation.layout.Column {
                listOf(
                    null, SelfUpdate.Step.Checking, SelfUpdate.Step.Latest, SelfUpdate.Step.Downloading("0.82.0", 42),
                    SelfUpdate.Step.Waiting("0.82.0"), SelfUpdate.Step.Installing("0.82.0"),
                    SelfUpdate.Step.Failed("No connection to GitHub. Check the network"),
                ).forEach { dev.nguekwang.vnitas.ui.temperatio.UpdateArea(it) {} }
            }
        }
    }

    /** The history of a service: what worked, what failed and why; and with nothing in it yet. */
    @Test fun historyPage() = shoot("settings-history") {
        androidx.compose.material3.Surface {
            dev.nguekwang.vnitas.ui.temperatio.HistoryTable(listOf(
                dev.nguekwang.vnitas.data.local.HistoryEntry("B2", "sync", false, "media", error = "Cannot connect to B2. Check the network", time = "2027-01-01 21:00:00"),
                dev.nguekwang.vnitas.data.local.HistoryEntry("B2", "sync", true, "media", files = 1234, removed = 2, time = "2027-01-01 20:00:00"),
                dev.nguekwang.vnitas.data.local.HistoryEntry("B2", "connect", true, "media", time = "2027-01-01 19:00:00"),
                dev.nguekwang.vnitas.data.local.HistoryEntry("App", "update", true, "v0.84.0 (95)", time = "2027-01-01 18:00:00"),
            ))
        }
    }

    /** The banner for a failed sync: what went wrong, then what to do, and no retry button. */
    @Test fun syncFailureBanner() = shoot("settings-sync-failure") {
        androidx.compose.material3.Surface {
            androidx.compose.foundation.layout.Column {
                dev.nguekwang.vnitas.ui.common.ErrorBanner(dev.nguekwang.vnitas.core.ErrorText.sync(java.net.UnknownHostException()))
                dev.nguekwang.vnitas.ui.common.ErrorBanner(dev.nguekwang.vnitas.core.ErrorText.sync(dev.nguekwang.vnitas.core.ApiException(401, "unauthorized", "")))
            }
        }
    }

    /** A folder played part way: the continue row on top (file and where it stopped), and a bar on each played file. */
    @Config(qualifiers = "w400dp-h900dp-xhdpi")
    @Test fun folderContinue() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<App>()
        kotlinx.coroutines.runBlocking {
            val files = (1..4).map { n ->
                dev.nguekwang.vnitas.data.db.MediaFile(
                    path = "Live/part$n.mp4", fileId = "id$n", name = "part$n.mp4", parent = "Live", ext = "mp4", kind = 1,
                    size = 700_000_000L, contentType = "video/mp4", modified = 1798684800000, sha1 = null, syncGen = 1,
                )
            }
            app.container.db.files().upsert(files)
            app.container.db.userData().savePosition(dev.nguekwang.vnitas.data.db.PlaybackPosition("Live/part1.mp4", 3_000_000, 3_600_000, 1798684800000))
            app.container.db.userData().savePosition(dev.nguekwang.vnitas.data.db.PlaybackPosition("Live/part2.mp4", 1_234_000, 3_600_000, 1798684900000))
        }
        shoot("folder-continue") { activity ->
            val context = LocalContext.current
            val nav = rememberNavController()
            val scope = rememberCoroutineScope()
            val actions = remember {
                Actions(app.container, PlayerConnection(context), nav, context, scope, SnackbarHostState())
            }
            NavHost(nav, startDestination = "s") { composable("s") { dev.nguekwang.vnitas.ui.files.BrowseScreen(actions, "Live") } }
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
        NavHost(nav, startDestination = "s") { composable("s") { androidx.compose.material3.Surface { TemperatioScreen(actions) } } }
    }
}
