package dev.nguekwang.vnitas.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import dev.nguekwang.vnitas.OwnClock
import dev.nguekwang.vnitas.data.local.HistoryEntry
import dev.nguekwang.vnitas.ui.temperatio.HistoryTable
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The history table: a tap on a column's title narrows it down, a tap on a row shows the reason. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = dev.nguekwang.vnitas.App::class)
class HistoryTableTest {
    private val clock = OwnClock()

    private fun settle() = repeat(15) { Snapshot.sendApplyNotifications(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); clock.frame(); Thread.sleep(30) }

    private fun roots(v: View): List<RootForTest> =
        listOfNotNull(v as? RootForTest) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { roots(g.getChildAt(it)) } } ?: emptyList())

    /** Of every window: the screen, and a menu or page open over it. */
    private fun nodes(): List<SemanticsNode> =
        WindowInspector.getGlobalWindowViews().flatMap(::roots).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }

    private fun texts(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    private fun tap(n: SemanticsNode) { n.config[SemanticsActions.OnClick].action!!(); settle() }

    /** The last one: a menu is over the table. */
    private fun tap(text: String) = tap(
        nodes().lastOrNull { texts(it) == listOf(text) && SemanticsActions.OnClick in it.config }
            ?: throw AssertionError("no \"$text\" to tap in ${WindowInspector.getGlobalWindowViews().size} windows: ${nodes().map(::texts)}"),
    )

    private fun rows(): List<List<String>> {
        // A list measures its new rows when it is drawn, which nothing does here by itself.
        WindowInspector.getGlobalWindowViews().filter { it.width > 0 && it.height > 0 }
            .forEach { it.draw(Canvas(Bitmap.createBitmap(it.width, it.height, Bitmap.Config.ARGB_8888))) }
        settle()
        return nodes().map(::texts).filter { it.size >= 3 }.map { it.take(3) }
    }

    @Test fun titlesNarrowDownAndRowsOpen() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        controller.get().setContent(clock.recomposer) {
            VNITASTheme {
                Surface {
                    HistoryTable(listOf(
                        HistoryEntry("B2", "sync", false, "media", error = "No network", time = "2027-01-03 21:00:00"),
                        HistoryEntry("B2", "sync", true, "media", files = 12, time = "2027-01-02 21:00:00"),
                        HistoryEntry("GitHub", "connect", false, error = "Refused", time = "2027-01-01 21:00:00"),
                    ))
                }
            }
        }
        settle()
        val failedB2 = listOf("b2", "2027-01-03 21:00:00", "failed")
        val git = listOf("git", "2027-01-01 21:00:00", "failed")
        assertEquals(listOf(failedB2, listOf("b2", "2027-01-02 21:00:00", "ok"), git), rows())

        tap("Status"); tap("failed")
        assertEquals(listOf(failedB2, git), rows())
        tap("Target"); tap("b2")
        assertEquals(listOf(failedB2), rows())

        tap(nodes().first { texts(it).take(3) == failedB2 })
        assertTrue(nodes().any { n -> texts(n).any { "No network" in it } })
        val view = controller.get().window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File("build/screens").apply { mkdirs() }.let { File(it, "settings-history-filtered.png") }
            .outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // "all" takes the choice back.
        tap("b2"); tap("all")
        assertEquals(listOf(failedB2, git), rows())

        // The time's title opens the calendar.
        tap("Time")
        assertTrue(nodes().any { "Cancel" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
        controller.pause().stop().destroy()
        clock.stop()
    }
}
