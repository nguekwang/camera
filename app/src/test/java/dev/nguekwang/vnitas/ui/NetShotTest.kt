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
import dev.nguekwang.vnitas.net.NetFound
import dev.nguekwang.vnitas.net.NetItem
import dev.nguekwang.vnitas.net.NetKind
import dev.nguekwang.vnitas.net.NetSource
import dev.nguekwang.vnitas.ui.net.NetContent
import dev.nguekwang.vnitas.ui.net.NetHits
import dev.nguekwang.vnitas.ui.net.NetList
import dev.nguekwang.vnitas.ui.net.NetSources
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
    private val sources = listOf("samplemusic", "pier9sessions", "harborlights").mapIndexed { n, it ->
        NetSource.of("@$it")!!.copy(channelId = "UC" + "$n".repeat(22), title = "@$it")
    } + NetSource.of("@nightferry")!! + NetSource.of("https://vimeo.com/channels/staffpicks")!!
    private val items = List(12) {
        NetItem("i$it", "u", "Harbor Light $it (Official Video)", "c", 150L + it * 37, 1_797_638_400_000 - it * 800_000_000L, 1200L * it, kind = NetKind.entries[it % 3])
    }

    /** Draws the screen after tapping the points of [taps] (in dp) one after another. */
    private fun shoot(name: String, taps: List<Pair<Float, Float>> = emptyList(), ok: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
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
                androidx.compose.material3.Surface { content() }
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
            tap(view, x * d, y * d)
            settle()
            draw("$name-tap${n + 1}")
        }
        if (ok) {
            // A dialog is a window of its own.
            val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
            val bmp = Bitmap.createBitmap(dialog.width, dialog.height, Bitmap.Config.ARGB_8888)
            dialog.draw(Canvas(bmp))
            File("build/screens/$name-dialog.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            tap(dialog, 229f * d, 240f * d)
        }
        controller.pause().stop().destroy()
        clock.stop()
    }

    private fun tap(on: View, x: Float, y: Float) = listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
        on.dispatchTouchEvent(MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), action, x, y, 0))
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** Every channel shows its ID; the one still being looked up does not have it yet. A tap opens it. */
    @Test fun channels() {
        var opened: NetSource? = null
        shoot("net-0-channels", taps = listOf(200f to 168f)) { NetSources(sources, setOf("@nightferry"), onOpen = { opened = it }) }
        assertEquals(sources[1], opened)
    }

    /** A name was searched: a tap on one adds it, and on one that is there already opens it. */
    @Test fun search() {
        val band = NetSource.of("UC" + "b".repeat(22))!!.copy(title = "@harborband")
        val song = NetSource.of("https://www.youtube.com/watch?v=v1")!!.copy(title = "Harbor Light (Official Video)")
        val list = NetSource.of("https://www.youtube.com/playlist?list=PL1")!!.copy(title = "Harbor Album")
        val hits = NetHits(listOf(NetFound(sources[0], "Sample Music"), NetFound(band, "Harbor Band"), NetFound(song, "Harbor Band"), NetFound(list, "Harbor Band")))
        val did = mutableListOf<String>()
        // Below the field (64), the one channel (56) and the divider (17), each found row is 64 high.
        shoot("net-5-search", taps = listOf(200f to 170f, 200f to 234f)) {
            NetSources(sources.take(1), emptySet(), hits, onOpen = { did += "open ${it.key}" }, onAdd = { did += "add ${it.key}" })
        }
        assertEquals(listOf("open @samplemusic", "add ${band.key}"), did)
    }

    /** The only entry of a page is picked from the start. */
    @Test fun onePage() {
        var saved = emptyList<NetItem>()
        shoot("net-6-page", taps = listOf(298f to 832f), ok = true) {
            NetContent(false, NetList(items.take(1)), emptySet(), emptyMap(), onSave = { picked, _, _ -> saved = picked; true })
        }
        assertEquals(items.take(1), saved)
    }

    @Test fun filterFields() = shoot("net-1-filter") { NetContent(true, NetList(items), setOf("i2"), emptyMap(), filterOpen = true) }

    @Test fun states() {
        shoot("net-2-reading") { NetContent(true, NetList(), emptySet(), emptyMap()) }
        shoot("net-3-saving") { NetContent(true, NetList(items), setOf("i2"), mapOf("i0" to 0.6f, "i1" to 0f)) }
    }

    /** Select all takes what is not saved yet and not being saved; the save button then asks how. */
    @Test fun selectAllThenSave() {
        var saved = emptyList<NetItem>()
        shoot("net-4-select", taps = listOf(28f to 24f, 298f to 832f), ok = true) {
            NetContent(true, NetList(items), setOf("i2"), mapOf("i5" to 0.3f), onSave = { picked, _, _ -> saved = picked; true })
        }
        assertEquals(items.map { it.id } - setOf("i2", "i5"), saved.map { it.id })
    }
}
