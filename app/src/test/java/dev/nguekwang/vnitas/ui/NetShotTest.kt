package dev.nguekwang.vnitas.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.snapshots.Snapshot
import dev.nguekwang.vnitas.OwnClock
import dev.nguekwang.vnitas.net.NetItem
import dev.nguekwang.vnitas.net.NetKind
import dev.nguekwang.vnitas.net.NetSource
import dev.nguekwang.vnitas.ui.net.NetContent
import dev.nguekwang.vnitas.ui.net.NetList
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the indago tab and picks with the select all box. Images go to build/screens/. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = android.app.Application::class)
class NetShotTest {
    private val sources = listOf("@samplemusic", "@pier9sessions").map { NetSource.of(it)!! }
    private val items = List(12) {
        NetItem("i$it", "u", "Harbor Light $it (Official Video)", "c", 150L + it * 37, 1_797_638_400_000 - it * 800_000_000L, 1200L * it)
    }

    /** Draws the screen after tapping the points of [taps] (in dp) one after another. */
    private fun shoot(name: String, filterOpen: Boolean = false, list: NetList = NetList(items), running: Map<String, Float> = emptyMap(), taps: List<Pair<Float, Float>> = emptyList()): List<NetItem> {
        var saved = emptyList<NetItem>()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val view = controller.get().window.decorView
        val clock = OwnClock()
        fun settle() = repeat(8) {
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            clock.frame()
            view.measure(View.MeasureSpec.makeMeasureSpec(view.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(view.height, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, view.width, view.height)
        }
        controller.get().setContent(clock.recomposer) {
            VNITASTheme {
                androidx.compose.material3.Surface {
                    NetContent(sources, sources[0], NetKind.VIDEO, list, setOf("i2"), running, filterOpen = filterOpen,
                        onSave = { picked, _, _ -> saved = picked; true })
                }
            }
        }
        settle()
        val d = view.resources.displayMetrics.density
        fun draw(file: String) {
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            File("build/screens").apply { mkdirs() }.let { File(it, "$file.png") }.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        draw(name)
        taps.forEachIndexed { n, (x, y) ->
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                view.dispatchTouchEvent(MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), action, x * d, y * d, 0))
                shadowOf(Looper.getMainLooper()).idle()
            }
            settle()
            draw("$name-tap${n + 1}")
        }
        controller.pause().stop().destroy()
        clock.stop()
        return saved
    }

    @Test fun filterFields() { shoot("net-1-filter", filterOpen = true) }

    @Test fun states() {
        shoot("net-2-reading", list = NetList())
        shoot("net-3-saving", running = mapOf("i0" to 0.6f, "i1" to 0f))
    }

    /** Select all takes what is not saved yet and not being saved, and the save button gives exactly those. */
    @Test fun selectAllThenSave() {
        val got = shoot("net-4-select", running = mapOf("i5" to 0.3f), taps = listOf(28f to 120f, 360f to 832f))
        assertEquals(items.map { it.id } - setOf("i2", "i5"), got.map { it.id })
    }
}
